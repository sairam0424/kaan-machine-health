#!/usr/bin/env python3
"""Fine-tune Gemma 3 270M (LoRA, Unsloth + TRL) on the faithful examples kept by `narrator-check --keep`, then merge to 16-bit.

NOT RUN ON THIS MAC. It needs a CUDA GPU (a free Colab T4 is enough) and follows Unsloth's published Gemma 3 (270M)
notebook. Read it, run it in Colab, and treat the first run as an experiment: the checks that matter are the ones the
app applies afterwards (`Faithfulness`), not the training loss.

Inputs: a chat-format jsonl (`{"id", "split", "teacher", "messages": [user, assistant]}`) written by `narrator-check --keep`.
The `train` split trains, the `validation` split is only for loss monitoring: when it is not empty the trainer should log
a validation loss about twice per epoch, every max(1, ceil(train examples / batch size) // 2) steps (so with 200 examples
and batch size 8, every 12 steps: about 6 points over 3 epochs). Look for eval_loss: one that rises while the training
loss falls suggests overfitting; it is a hint, not a test.
The `test` split is never written to that file, so it cannot be trained on by accident.

Output: a merged 16-bit Hugging Face folder for `export_litertlm.sh`. Merge before export: runtime LoRA adapters were
reported to apply only during prefill in LiteRT-LM 0.20 (not re-checked for 0.21, the version the app uses), so an
unmerged adapter could behave differently on the phone.

Colab setup (one cell):  pip install unsloth   (it pins compatible torch, transformers and trl)

Licence: the base model is under the Gemma Terms of Use. A fine-tune is a "Model Derivative": keep the terms with it,
mark that it was modified, and carry the notice text given in ml/README.md.
"""

import argparse
import json
import math
import sys

BASE_MODEL = "unsloth/gemma-3-270m-it"
MAX_SEQ_LENGTH = 1024
# Validation loss is computed this many times per epoch, when a validation split exists.
EVALUATIONS_PER_EPOCH = 2
# Gemma 3 chat markers, so the loss is taken on the answer only and never on the prompt.
INSTRUCTION_PART = "<start_of_turn>user\n"
RESPONSE_PART = "<start_of_turn>model\n"


def read_split(path, wanted):
    with open(path, encoding="utf-8") as handle:
        rows = [json.loads(line) for line in handle if line.strip()]
    kept = [row for row in rows if row["split"] == wanted]
    if any(row["split"] == "test" for row in rows):
        sys.exit(
            "error: the training file contains test-split examples; rebuild it with narrator-check --keep"
        )
    return kept


def main():
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument(
        "--data", required=True, help="chat-format jsonl from narrator-check --keep"
    )
    p.add_argument("--out", required=True, help="folder for the merged 16-bit model")
    p.add_argument("--epochs", type=float, default=3.0)
    p.add_argument("--batch-size", type=int, default=8)
    p.add_argument("--learning-rate", type=float, default=5e-5)
    p.add_argument(
        "--rank", type=int, default=128, help="LoRA rank; alpha is set equal to it"
    )
    p.add_argument("--seed", type=int, default=3407)
    args = p.parse_args()

    train_rows = read_split(args.data, "train")
    validation_rows = read_split(args.data, "validation")
    if len(train_rows) < 200:
        sys.exit(
            f"error: only {len(train_rows)} training examples; make more with teacher_generate.py first (200 is only the floor; more is better)"
        )
    print(
        f"training examples: {len(train_rows)}, validation examples: {len(validation_rows)}"
    )

    # Heavy imports after argument checking, so --help and the file checks work without a GPU.
    # unsloth must be imported before trl, transformers and peft: it patches them when it loads, and a class bound
    # earlier (SFTTrainer) would stay unpatched. Unsloth's own notebooks import it first.
    from unsloth import FastModel
    from unsloth.chat_templates import get_chat_template, train_on_responses_only
    from datasets import Dataset
    from trl import SFTConfig, SFTTrainer

    model, tokenizer = FastModel.from_pretrained(
        model_name=BASE_MODEL,
        max_seq_length=MAX_SEQ_LENGTH,
        load_in_4bit=False,  # 16-bit LoRA: a 270M model is small, and 4-bit would cost accuracy on exact numbers
        load_in_8bit=False,
        full_finetuning=False,
    )
    model = FastModel.get_peft_model(
        model,
        finetune_vision_layers=False,
        finetune_language_layers=True,
        finetune_attention_modules=True,
        finetune_mlp_modules=True,
        r=args.rank,
        lora_alpha=args.rank,
        lora_dropout=0,
        bias="none",
        random_state=args.seed,
    )
    tokenizer = get_chat_template(tokenizer, chat_template="gemma3")

    def to_text(rows):
        # The template adds <bos> itself and the tokenizer would add a second one: strip the first so there is exactly one.
        texts = [
            tokenizer.apply_chat_template(
                row["messages"], tokenize=False, add_generation_prompt=False
            ).removeprefix("<bos>")
            for row in rows
        ]
        return Dataset.from_dict({"text": texts})

    # Without these the trainer never evaluates, even when an eval_dataset is given. The argument names (eval_strategy,
    # eval_steps) are the ones in Unsloth's FunctionGemma (270M) notebook; this script itself has never been run.
    # eval_steps comes from the data, so even the smallest allowed run (200 examples) is evaluated more than once.
    steps_per_epoch = math.ceil(len(train_rows) / args.batch_size)
    eval_steps = max(1, steps_per_epoch // EVALUATIONS_PER_EPOCH)
    evaluation = (
        {"eval_strategy": "steps", "eval_steps": eval_steps} if validation_rows else {}
    )
    trainer = SFTTrainer(
        model=model,
        tokenizer=tokenizer,
        train_dataset=to_text(train_rows),
        eval_dataset=to_text(validation_rows) if validation_rows else None,
        args=SFTConfig(
            **evaluation,
            dataset_text_field="text",
            per_device_train_batch_size=args.batch_size,
            gradient_accumulation_steps=1,
            warmup_steps=5,
            num_train_epochs=args.epochs,
            learning_rate=args.learning_rate,
            logging_steps=10,
            optim="adamw_8bit",
            weight_decay=0.01,
            lr_scheduler_type="linear",
            seed=args.seed,
            report_to="none",
        ),
    )
    trainer = train_on_responses_only(
        trainer, instruction_part=INSTRUCTION_PART, response_part=RESPONSE_PART
    )
    trainer.train()

    model.save_pretrained_merged(args.out, tokenizer, save_method="merged_16bit")
    print(f"merged model written to {args.out}")


if __name__ == "__main__":
    main()
