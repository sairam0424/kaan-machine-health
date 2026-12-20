"""Offline tests for teacher_generate.py against a local fake endpoint. Run: PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s ml -v"""

import contextlib
import io
import json
import os
import re
import socket
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from unittest import mock

import fcntl

import teacher_generate as tg

KEY = "unit-test-key-0123456789"
REPLY_TEXT = '{"en": "ok", "hi": "ठीक"}'


class Fake(BaseHTTPRequestHandler):
    """The first path segment picks a behaviour; `n` counts the POSTs seen so far on that segment (this one included)."""

    def log_message(self, *args):
        pass

    def do_GET(self):
        # A followed redirect arrives as a GET (urllib turns a redirected POST into one) and keeps the request headers,
        # so it must be recorded too: otherwise a key forwarded to the redirect target would go unseen.
        self.server.hits.append(
            {
                "path": self.path,
                "method": "GET",
                "auth": self.headers.get("Authorization"),
                "x_api_key": self.headers.get("x-api-key"),
                "body": None,
            }
        )
        self.send_response(200)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def send_json(self, payload, status=200, extra_headers=()):
        data = json.dumps(payload).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        for name, value in extra_headers:
            self.send_header(name, value)
        self.end_headers()
        self.wfile.write(data)

    def send_status(self, status, extra_headers=()):
        self.send_response(status)
        for name, value in extra_headers:
            self.send_header(name, value)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_POST(self):
        length = int(self.headers.get("Content-Length", 0))
        body = json.loads(self.rfile.read(length))
        self.server.hits.append(
            {
                "path": self.path,
                "auth": self.headers.get("Authorization"),
                "x_api_key": self.headers.get("x-api-key"),
                "body": body,
            }
        )
        segment = self.path.split("/")[1]
        n = sum(1 for h in self.server.hits if h["path"].split("/")[1] == segment)
        if segment.startswith("redirect"):
            self.send_response(302)
            self.send_header(
                "Location",
                f"http://127.0.0.1:{self.server.server_port}/elsewhere/chat/completions",
            )
            self.end_headers()
            return
        if segment.startswith("unauthorised"):
            self.send_status(401)
            return
        retry_after = re.fullmatch(r"retry-after-(\d+)-once", segment)
        if retry_after and n == 1:
            self.send_status(429, [("Retry-After", retry_after.group(1))])
            return
        if segment == "always-429":
            self.send_status(429)
            return
        if segment == "always-503":
            self.send_status(503)
            return
        if segment == "errors-twice" and n <= 2:
            self.send_status(503)
            return
        if segment == "glitch-reset" and n == 1:
            return  # closes the connection without any answer
        if segment == "glitch-truncated" and n == 1:
            self.send_response(200)
            self.send_header("Content-Length", "1000")
            self.end_headers()
            self.wfile.write(b'{"choices"')
            return
        if segment == "glitch-utf8" and n == 1:
            data = b"\xff\xfe\xfd"
            self.send_response(200)
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
            return
        if segment == "rendezvous":
            # Holds every reply until four requests are in flight, then releases them together, so the client really
            # has four replies to save at the same moment. A wait that times out breaks the barrier, which a test can see.
            barrier = getattr(self.server, "barrier", None)
            if barrier is not None:
                try:
                    barrier.wait(timeout=5)
                except threading.BrokenBarrierError:
                    pass
        if segment == "odd-reply":
            # "\ud800" is a lone surrogate: valid JSON, but it cannot be written to a UTF-8 file as it is.
            self.send_json(
                {
                    "choices": [{"message": {"content": "ab\ud800cd"}}],
                    "usage": {"prompt_tokens": 100, "completion_tokens": 50},
                }
            )
            return
        if segment == "empty-reply":
            self.send_json(
                {
                    "choices": [{"message": {"content": None}}],
                    "usage": {"prompt_tokens": 100, "completion_tokens": 50},
                }
            )
            return
        usage = {"prompt_tokens": 100, "completion_tokens": 50}
        if segment == "no-usage":
            usage = None
        elif segment == "zero-usage":
            usage = {"prompt_tokens": 0, "completion_tokens": 0}
        if self.path.endswith("/messages"):
            payload = {"content": [{"type": "text", "text": REPLY_TEXT}]}
            if usage is not None:
                payload["usage"] = {
                    "input_tokens": usage["prompt_tokens"] or 100,
                    "output_tokens": usage["completion_tokens"] or 50,
                }
        else:
            payload = {"choices": [{"message": {"content": REPLY_TEXT}}]}
            if usage is not None:
                payload["usage"] = usage
        if segment not in ("no-usage", "zero-usage"):
            payload["model"] = "served-" + body["model"]
        self.send_json(payload)


class RaisingOpener:
    """Stands in for the URL opener: every call answers with the given HTTP status, and can run a hook first."""

    def __init__(self, status, on_call=None):
        self.status = status
        self.on_call = on_call
        self.calls = 0

    def open(self, request, timeout=None):
        self.calls += 1
        if self.on_call:
            self.on_call()
        error = tg.urllib.error.HTTPError("http://x", self.status, "x", {}, None)
        error.close()  # nothing was opened; closing it keeps the interpreter from warning about it later
        raise error


class TeacherGenerateTest(unittest.TestCase):
    def setUp(self):
        # Threading, so replies can genuinely overlap; a short poll interval, so teardown does not wait half a second.
        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Fake)
        self.server.hits = []
        threading.Thread(
            target=self.server.serve_forever,
            kwargs={"poll_interval": 0.01},
            daemon=True,
        ).start()
        self.addCleanup(self.server.server_close)
        self.addCleanup(self.server.shutdown)
        self.base = f"http://127.0.0.1:{self.server.server_port}"
        self.dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)
        self.scenarios = os.path.join(self.dir.name, "scenarios.jsonl")
        self.out = os.path.join(self.dir.name, "replies.jsonl")
        self.key_file = os.path.join(self.dir.name, "key")
        self.write_key(KEY + "\n")
        self.write_scenarios(4)
        self.sleeps = []

    def write_key(self, text):
        with open(self.key_file, "w", encoding="utf-8") as handle:
            handle.write(text)
        os.chmod(self.key_file, 0o600)

    def write_scenarios(self, train_count, prompt_for=lambda i: f"prompt {i}"):
        rows = [
            {
                "id": f"s{i}",
                "split": "train",
                "input": {"n": i},
                "teacher_prompt": prompt_for(i),
            }
            for i in range(train_count)
        ]
        rows.append(
            {
                "id": "s9",
                "split": "test",
                "input": {"n": 9},
                "teacher_prompt": "held out",
            }
        )
        with open(self.scenarios, "w", encoding="utf-8") as handle:
            handle.write("\n".join(json.dumps(r) for r in rows) + "\n")

    def write_replies(self, rows):
        with open(self.out, "w", encoding="utf-8") as handle:
            for row in rows:
                handle.write(json.dumps(row, ensure_ascii=False) + "\n")

    def fast(self):
        """Replace the waiting between retries with a recorder, so retry tests take no time."""
        patcher = mock.patch.object(tg, "sleep", self.sleeps.append)
        patcher.start()
        self.addCleanup(patcher.stop)

    def run_main(self, *extra, base=None, models=("model-a",), key_file=None):
        argv = [
            "--scenarios",
            self.scenarios,
            "--out",
            self.out,
            "--workers",
            "1",
            "--retries",
            "0",
        ]
        for model in models:
            argv += ["--model", model]
        argv += [
            "--base-url",
            base or self.base,
            "--key-file",
            key_file or self.key_file,
        ]
        argv += list(extra)
        out, err = io.StringIO(), io.StringIO()
        code = 0
        with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
            try:
                code = tg.main(argv)
            except SystemExit as e:
                code = e.code
        self.assertNotIn(
            KEY, out.getvalue() + err.getvalue(), "the key must never be printed"
        )
        return code, out.getvalue(), err.getvalue()

    def replies(self, path=None):
        with open(path or self.out, encoding="utf-8") as handle:
            return [json.loads(line) for line in handle if line.strip()]

    def sent_prompts(self):
        return [h["body"]["messages"][0]["content"] for h in self.server.hits]

    def test_writes_one_reply_per_training_scenario_and_skips_the_test_split(self):
        code, out, _ = self.run_main()
        self.assertEqual(0, code)
        rows = self.replies()
        self.assertEqual(["s0", "s1", "s2", "s3"], sorted(r["id"] for r in rows))
        self.assertEqual({"model-a"}, {r["teacher"] for r in rows})
        self.assertEqual(REPLY_TEXT, rows[0]["raw"])
        self.assertEqual({"n": int(rows[0]["id"][1:])}, rows[0]["input"])
        self.assertNotIn("held out", json.dumps(self.server.hits))

    def test_sends_the_key_in_the_header_and_never_in_the_body_or_the_output_file(self):
        self.run_main()
        scheme = "Bear" + "er"
        self.assertTrue(all(h["auth"] == f"{scheme} {KEY}" for h in self.server.hits))
        self.assertNotIn(KEY, json.dumps([h["body"] for h in self.server.hits]))
        with open(self.out, encoding="utf-8") as handle:
            self.assertNotIn(KEY, handle.read())

    def test_a_second_run_resumes_and_asks_for_nothing_it_already_has(self):
        self.run_main()
        hits = len(self.server.hits)
        code, out, _ = self.run_main()
        self.assertEqual(0, code)
        self.assertEqual(hits, len(self.server.hits))
        self.assertEqual(4, len(self.replies()))
        self.assertIn("to ask: 0", out)

    # Round 2 changed this on purpose: several teachers used to take turns by position in the list, which moved a
    # scenario to another teacher whenever --splits, --limit or the file changed. They are now chosen by a stable hash.
    def test_several_models_share_the_scenarios_by_a_hash_of_each_id(self):
        models = ("model-a", "model-b")
        self.write_scenarios(20)
        self.run_main(models=models)
        by_id = {r["id"]: r["teacher"] for r in self.replies()}
        self.assertEqual({"model-a", "model-b"}, set(by_id.values()))
        for scenario_id, teacher in by_id.items():
            self.assertEqual(tg.choose_model(models, scenario_id), teacher)

    def test_dry_run_sends_nothing_and_needs_no_key(self):
        code, out, _ = self.run_main(
            "--dry-run", key_file=os.path.join(self.dir.name, "missing")
        )
        self.assertEqual(0, code)
        self.assertEqual([], self.server.hits)
        self.assertIn("to ask: 4", out)
        self.assertIn("prompt 0", out)
        self.assertFalse(os.path.exists(self.out))

    def test_a_key_file_other_users_can_read_is_refused_before_any_request(self):
        os.chmod(self.key_file, 0o644)
        code, _, err = self.run_main()
        self.assertEqual(2, code)
        self.assertIn("chmod 600", err)
        self.assertEqual([], self.server.hits)

    def test_a_plain_http_remote_endpoint_is_refused(self):
        code, _, err = self.run_main(base="http://api.example.com/v1")
        self.assertEqual(2, code)
        self.assertIn("https", err)
        self.assertEqual([], self.server.hits)

    def test_a_redirect_is_never_followed_so_the_key_cannot_travel_to_another_host(
        self,
    ):
        code, _, _ = self.run_main(base=self.base + "/redirect")
        self.assertEqual(1, code)
        self.assertEqual(
            [],
            [h for h in self.server.hits if h["path"].startswith("/elsewhere")],
            "nothing may reach the redirect target",
        )
        self.assertEqual(
            ["POST"] * len(self.server.hits),
            [h.get("method", "POST") for h in self.server.hits],
        )
        self.assertFalse(os.path.exists(self.out) and self.replies())

    def test_a_refused_key_stops_the_run_at_once(self):
        code, _, err = self.run_main(base=self.base + "/unauthorised")
        self.assertEqual(1, code)
        self.assertIn("refused the key", err)
        self.assertEqual(1, len(self.server.hits))

    def test_the_spend_cap_stops_the_run(self):
        code, out, err = self.run_main(
            "--price-in", "1000", "--price-out", "1000", "--max-spend-usd", "0.20"
        )
        self.assertEqual(1, code)
        self.assertIn("spend cap", err)
        self.assertEqual(
            2, len(self.server.hits), "0.15 per reply: the second reply passes 0.20"
        )
        self.assertIn("measured spend: $0.30", out)

    def test_a_spend_cap_without_prices_is_a_usage_error(self):
        code, _, err = self.run_main("--max-spend-usd", "1")
        self.assertEqual(2, code)
        self.assertIn("--price-in", err)

    def test_the_anthropic_style_api_uses_its_own_path_header_and_reply_shape(self):
        code, _, _ = self.run_main("--api", "anthropic")
        self.assertEqual(0, code)
        self.assertTrue(
            all(
                h["path"] == "/v1/messages"
                and h["x_api_key"] == KEY
                and h["auth"] is None
                for h in self.server.hits
            )
        )
        self.assertEqual(REPLY_TEXT, self.replies()[0]["raw"])

    # --- review finding 0: a key that breaks the request must never be echoed ---

    def test_a_key_file_with_a_line_break_inside_is_refused_and_never_echoed(self):
        self.write_key("sekret-part-one\nsekret-part-two\n")
        code, out, err = self.run_main()
        self.assertEqual(2, code)
        self.assertEqual([], self.server.hits)
        self.assertNotIn("sekret", out + err)

    def test_a_key_file_with_a_space_or_a_non_ascii_character_is_refused_and_never_echoed(
        self,
    ):
        for text in ("sekret one", "sekret\u00e9", "sekret\x07bell"):
            with self.subTest(text=text):
                self.write_key(text)
                code, out, err = self.run_main()
                self.assertEqual(2, code)
                self.assertNotIn("sekret", out + err)
        self.assertEqual([], self.server.hits)

    def test_an_exception_whose_text_holds_a_header_is_reported_by_class_name_only(
        self,
    ):
        def build_with_a_header_the_http_library_rejects(*args, **kwargs):
            return tg.urllib.request.Request(
                self.base + "/chat/completions",
                data=b"{}",
                headers={"Authorization": "x\nSECRET-LEAK"},
                method="POST",
            )

        with mock.patch.object(
            tg, "build_request", build_with_a_header_the_http_library_rejects
        ):
            code, out, err = self.run_main()
        self.assertEqual(1, code)
        self.assertNotIn("SECRET-LEAK", out + err)
        self.assertNotIn("Traceback", err)
        self.assertIn("ValueError", out)

    # --- review finding 1: back-off, Retry-After, and what counts toward giving up ---

    def test_retry_after_is_honoured(self):
        self.fast()
        code, _, _ = self.run_main(
            "--retries", "2", base=self.base + "/retry-after-3-once"
        )
        self.assertEqual(0, code)
        self.assertEqual([3], self.sleeps)
        self.assertEqual(4, len(self.replies()))

    def test_retry_after_is_capped_at_sixty_seconds(self):
        self.fast()
        self.run_main("--retries", "2", base=self.base + "/retry-after-500-once")
        self.assertEqual([60], self.sleeps)

    def test_back_off_grows_with_jitter_when_there_is_no_retry_after(self):
        self.fast()
        code, _, _ = self.run_main("--retries", "5", base=self.base + "/errors-twice")
        self.assertEqual(0, code)
        self.assertEqual(2, len(self.sleeps))
        self.assertTrue(1.0 <= self.sleeps[0] <= 2.0, self.sleeps)
        self.assertTrue(2.0 <= self.sleeps[1] <= 4.0, self.sleeps)

    def test_back_off_never_exceeds_sixty_seconds(self):
        for attempt in (0, 3, 10, 40):
            with self.subTest(attempt=attempt):
                self.assertLessEqual(tg.backoff_delay(attempt), 60.0)
        self.assertGreaterEqual(tg.backoff_delay(40), 30.0)
        self.assertEqual(60.0, tg.backoff_delay(0, retry_after=500))
        self.assertEqual(7.0, tg.backoff_delay(0, retry_after=7))

    def test_five_retries_is_the_default(self):
        args = tg.build_parser().parse_args(
            ["--scenarios", "a", "--out", "b", "--model", "m"]
        )
        self.assertEqual(5, args.retries)

    def test_rate_limit_answers_do_not_count_toward_the_consecutive_failure_abort(self):
        self.write_scenarios(12)
        code, _, err = self.run_main(base=self.base + "/always-429")
        self.assertEqual(1, code)
        self.assertEqual(12, len(self.server.hits), "all 12 were still asked")
        self.assertNotIn("stopped early", err)

    def test_a_long_run_of_rate_limited_requests_does_stop_in_the_end(self):
        self.write_scenarios(12)
        with mock.patch.object(tg, "ABORT_AFTER_CONSECUTIVE_RATE_LIMITS", 3):
            code, _, err = self.run_main(base=self.base + "/always-429")
        self.assertEqual(1, code)
        self.assertEqual(3, len(self.server.hits))
        self.assertIn("rate limited", err)

    def test_other_failures_still_abort_the_run_after_eight_in_a_row(self):
        self.write_scenarios(12)
        code, _, err = self.run_main(base=self.base + "/always-503")
        self.assertEqual(1, code)
        self.assertEqual(8, len(self.server.hits))
        self.assertIn("in a row", err)

    # --- review finding 2: dropped connections, truncated and undecodable bodies are retried, not fatal ---

    def assert_recovers_from(self, kind):
        self.fast()
        out_file = os.path.join(self.dir.name, f"{kind}.jsonl")
        code, _, err = self.run_main(
            "--retries", "2", "--out", out_file, base=f"{self.base}/{kind}"
        )
        self.assertEqual(0, code, err)
        self.assertEqual(
            ["s0", "s1", "s2", "s3"], sorted(r["id"] for r in self.replies(out_file))
        )
        self.assertEqual(
            5, len(self.server.hits), "one failed attempt, then four replies"
        )
        self.assertEqual(1, len(self.sleeps))

    def test_a_connection_dropped_without_an_answer_is_retried(self):
        self.assert_recovers_from("glitch-reset")

    def test_a_truncated_body_is_retried(self):
        self.assert_recovers_from("glitch-truncated")

    def test_a_body_that_is_not_utf8_is_retried(self):
        self.assert_recovers_from("glitch-utf8")

    def test_those_failures_with_no_retries_left_count_as_failed_without_a_traceback(
        self,
    ):
        for kind in ("glitch-reset", "glitch-truncated", "glitch-utf8"):
            with self.subTest(kind=kind):
                out_file = os.path.join(self.dir.name, f"{kind}-none.jsonl")
                code, out, err = self.run_main(
                    "--out", out_file, base=f"{self.base}/{kind}"
                )
                self.assertEqual(1, code)
                self.assertNotIn("Traceback", err)
                self.assertIn("failed: 1", out)
                self.assertEqual(3, len(self.replies(out_file)))

    # --- review finding 3: the spend cap must not depend on the endpoint reporting usage ---

    def test_the_spend_cap_still_works_when_the_endpoint_reports_no_usage(self):
        for kind in ("no-usage", "zero-usage"):
            with self.subTest(kind=kind):
                before = len(self.server.hits)
                out_file = os.path.join(self.dir.name, f"{kind}.jsonl")
                code, _, err = self.run_main(
                    "--price-in", "1000", "--price-out", "1000",
                    "--max-spend-usd", "0.005",
                    "--out", out_file, base=f"{self.base}/{kind}",
                )  # fmt: skip
                self.assertEqual(1, code)
                self.assertIn("spend cap", err)
                self.assertEqual(1, len(self.server.hits) - before)
                usage = self.replies(out_file)[0]["usage"]
                self.assertTrue(usage["estimated"])
                self.assertGreater(usage["in"], 0)
                self.assertGreater(usage["out"], 0)

    def test_reported_usage_is_used_as_it_is_and_marked_not_estimated(self):
        self.run_main()
        self.assertEqual(
            {"in": 100, "out": 50, "estimated": False}, self.replies()[0]["usage"]
        )

    def test_failed_attempts_that_may_have_been_billed_are_charged_to_the_spend(self):
        self.fast()
        code, out, _ = self.run_main(
            "--retries", "2", "--price-in", "1000", "--price-out", "1000",
            base=self.base + "/always-503",
        )  # fmt: skip
        self.assertEqual(1, code)
        # 4 jobs x 3 attempts x 2 estimated input tokens = 24. A charge too many per job would give 32 and one too few 16
        # (the dollar amount rounds to $0.02 either way, which is why the exact token count is asserted).
        self.assertIn("tokens in/out: 24/0", out)
        self.assertIn("measured spend: $0.02", out)

    def test_a_rate_limited_attempt_is_not_charged(self):
        self.fast()
        _, out, _ = self.run_main(
            "--retries", "2", "--price-in", "1000", "--price-out", "1000",
            base=self.base + "/always-429",
        )  # fmt: skip
        self.assertIn("measured spend: $0.00", out)

    # --- review finding 4: no proxy, ever, because the key travels in a header ---

    def test_an_http_proxy_in_the_environment_is_never_used(self):
        listener = socket.socket()
        listener.bind(("127.0.0.1", 0))
        listener.listen(5)
        listener.settimeout(0.2)
        seen = []
        stop = threading.Event()

        def accept_loop():
            while not stop.is_set():
                try:
                    connection, _ = listener.accept()
                except socket.timeout:
                    continue
                except OSError:
                    return
                connection.settimeout(1)
                try:
                    seen.append(connection.recv(4096))
                except OSError:
                    seen.append(b"")
                connection.close()

        thread = threading.Thread(target=accept_loop, daemon=True)
        thread.start()
        self.addCleanup(thread.join)
        self.addCleanup(listener.close)
        self.addCleanup(stop.set)
        proxy = f"http://127.0.0.1:{listener.getsockname()[1]}"
        with mock.patch.dict(
            os.environ,
            {
                "http_proxy": proxy,
                "HTTP_PROXY": proxy,
                "https_proxy": proxy,
                "HTTPS_PROXY": proxy,
            },
        ):
            os.environ.pop("no_proxy", None)
            os.environ.pop("NO_PROXY", None)
            code, _, _ = self.run_main("--timeout", "3")
        self.assertEqual([], seen, "the proxy must receive nothing")
        self.assertEqual(0, code)
        self.assertEqual(4, len(self.server.hits))

    # --- review finding 5: resume only what is really done ---

    def test_every_reply_records_a_short_hash_of_the_prompt_that_produced_it(self):
        self.run_main()
        for row in self.replies():
            self.assertEqual(
                tg.prompt_sha(f"prompt {row['input']['n']}"), row["prompt_sha"]
            )
        self.assertEqual(16, len(self.replies()[0]["prompt_sha"]))

    def test_a_scenario_whose_prompt_was_edited_is_asked_again(self):
        self.run_main()
        self.write_scenarios(
            4, prompt_for=lambda i: "prompt 0 edited" if i == 0 else f"prompt {i}"
        )
        before = len(self.server.hits)
        code, out, _ = self.run_main()
        self.assertEqual(0, code)
        self.assertIn("to ask: 1", out)
        self.assertEqual(["prompt 0 edited"], self.sent_prompts()[before:])
        self.assertEqual(5, len(self.replies()))

    def test_replies_with_no_text_are_not_treated_as_done(self):
        sha = tg.prompt_sha
        self.write_replies(
            [
                {"id": "s0", "teacher": "model-a", "raw": None, "prompt_sha": sha("prompt 0")},
                {"id": "s1", "teacher": "model-a", "raw": "", "prompt_sha": sha("prompt 1")},
                {"id": "s2", "teacher": "model-a", "raw": "  \n", "prompt_sha": sha("prompt 2")},
                {"id": "s3", "teacher": "model-a", "raw": "fine", "prompt_sha": sha("prompt 3")},
            ]
        )  # fmt: skip
        code, out, _ = self.run_main()
        self.assertEqual(0, code)
        self.assertIn("to ask: 3", out)
        self.assertEqual(["prompt 0", "prompt 1", "prompt 2"], self.sent_prompts())

    def test_an_old_reply_without_a_hash_counts_as_done_only_when_it_has_text(self):
        self.write_replies(
            [
                {"id": "s0", "teacher": "model-a", "raw": "fine"},
                {"id": "s1", "teacher": "model-a", "raw": ""},
                {"id": "s2", "teacher": "model-a", "raw": "fine", "usage": {"in": 1, "out": 1}},
                {"id": "s3", "teacher": "model-b", "raw": "fine"},
            ]
        )  # fmt: skip
        code, out, _ = self.run_main()
        self.assertEqual(0, code)
        self.assertIn("to ask: 2", out)
        self.assertEqual(["prompt 1", "prompt 3"], self.sent_prompts())

    def test_an_endpoint_that_answers_with_no_text_writes_nothing_and_is_asked_again_later(
        self,
    ):
        code, out, _ = self.run_main(base=self.base + "/empty-reply")
        self.assertEqual(1, code)
        self.assertIn("failed: 4", out)
        self.assertEqual([], self.replies())
        before = len(self.server.hits)
        code, out, _ = self.run_main()
        self.assertEqual(0, code)
        self.assertIn("to ask: 4", out)
        self.assertEqual(4, len(self.server.hits) - before)

    def test_the_model_that_answered_is_recorded_next_to_the_one_asked_for(self):
        self.run_main()
        for row in self.replies():
            self.assertEqual("model-a", row["teacher"])
            self.assertEqual("served-model-a", row["answered_model"])

    def test_no_answered_model_is_recorded_when_the_reply_does_not_name_one(self):
        self.run_main(base=self.base + "/no-usage")
        self.assertTrue(all("answered_model" not in row for row in self.replies()))

    # --- review finding 9: an interrupted write must not swallow the next reply ---

    def test_a_partial_last_line_does_not_get_the_next_reply_glued_onto_it(self):
        with open(self.out, "w", encoding="utf-8") as handle:
            handle.write('{"id": "s0", "teach')
        code, _, _ = self.run_main()
        self.assertEqual(0, code)
        with open(self.out, encoding="utf-8") as handle:
            lines = [line for line in handle.read().split("\n") if line]
        self.assertEqual('{"id": "s0", "teach', lines[0])
        self.assertEqual(
            ["s0", "s1", "s2", "s3"],
            sorted(json.loads(line)["id"] for line in lines[1:]),
        )

    def test_a_file_that_ends_in_a_newline_gets_no_blank_line(self):
        self.write_replies([{"id": "s0", "teacher": "model-a", "raw": "fine"}])
        self.run_main()
        with open(self.out, encoding="utf-8") as handle:
            text = handle.read()
        self.assertNotIn("\n\n", text)
        self.assertTrue(text.endswith("\n"))

    # --- review finding 11: the held-out split is not sent by accident ---

    def test_the_test_split_is_refused_unless_explicitly_allowed(self):
        code, _, err = self.run_main("--splits", "train,test")
        self.assertEqual(2, code)
        self.assertIn("--allow-test-split", err)
        self.assertEqual([], self.server.hits)

    def test_the_test_split_is_sent_only_with_the_extra_flag(self):
        code, _, _ = self.run_main("--splits", "test", "--allow-test-split")
        self.assertEqual(0, code)
        self.assertEqual(["held out"], self.sent_prompts())

    # --- scripts2 #1: a scenario keeps its teacher whatever the file, splits or limit ---

    def test_a_scenario_keeps_its_teacher_when_the_file_order_the_splits_and_the_limit_change(
        self,
    ):
        models = ("model-a", "model-b")
        self.write_scenarios(20)
        first = os.path.join(self.dir.name, "first.jsonl")
        self.run_main("--out", first, models=models)
        before = {r["id"]: r["teacher"] for r in self.replies(first)}
        extra = [
            {
                "id": f"v{i}",
                "split": "validation",
                "input": {"n": i},
                "teacher_prompt": f"validation {i}",
            }
            for i in range(4)
        ]
        train = [
            {
                "id": f"s{i}",
                "split": "train",
                "input": {"n": i},
                "teacher_prompt": f"prompt {i}",
            }
            for i in reversed(range(20))
        ]
        with open(self.scenarios, "w", encoding="utf-8") as handle:
            handle.write("\n".join(json.dumps(r) for r in extra + train) + "\n")
        second = os.path.join(self.dir.name, "second.jsonl")
        self.run_main("--out", second, "--limit", "12", models=models)
        after = {r["id"]: r["teacher"] for r in self.replies(second)}
        shared = [i for i in after if i in before]
        self.assertGreaterEqual(len(shared), 7)
        for scenario_id in shared:
            self.assertEqual(before[scenario_id], after[scenario_id], scenario_id)

    def test_resuming_after_the_scenario_list_changed_asks_only_what_is_missing(self):
        models = ("model-a", "model-b")
        self.write_scenarios(20)
        self.run_main("--splits", "train", "--limit", "6", models=models)
        before = len(self.server.hits)
        rows = [
            {
                "id": f"v{i}",
                "split": "validation",
                "input": {"n": i},
                "teacher_prompt": f"validation {i}",
            }
            for i in range(3)
        ]  # an odd number in front shifts every later position by one
        with open(self.scenarios, encoding="utf-8") as handle:
            rows += [json.loads(line) for line in handle]
        with open(self.scenarios, "w", encoding="utf-8") as handle:
            handle.write("\n".join(json.dumps(r) for r in rows) + "\n")
        code, out, _ = self.run_main(models=models)
        self.assertEqual(0, code)
        self.assertIn("to ask: 17", out)
        self.assertEqual(17, len(self.server.hits) - before)

    # --- scripts2 #2: a retry loop looks at the stop state before every attempt and every sleep ---

    def test_ask_sends_nothing_when_the_run_is_already_stopping(self):
        opener = RaisingOpener(503)
        request = tg.urllib.request.Request("http://x", data=b"{}", method="POST")
        with self.assertRaises(tg.RequestFailed) as caught:
            tg.ask(opener, request, "openai", 1, 5, should_stop=lambda: True)
        self.assertTrue(caught.exception.stopped)
        self.assertEqual(0, opener.calls)

    def test_ask_does_not_sleep_when_the_run_started_stopping_during_the_attempt(self):
        self.fast()
        stopping = {"now": False}
        opener = RaisingOpener(503, on_call=lambda: stopping.update(now=True))
        request = tg.urllib.request.Request("http://x", data=b"{}", method="POST")
        with self.assertRaises(tg.RequestFailed) as caught:
            tg.ask(opener, request, "openai", 1, 5, should_stop=lambda: stopping["now"])
        self.assertTrue(caught.exception.stopped)
        self.assertEqual(1, opener.calls)
        self.assertEqual([], self.sleeps)

    def test_ask_stops_after_a_sleep_during_which_the_run_started_stopping(self):
        stopping = {"now": False}

        def sleeper(seconds):
            self.sleeps.append(seconds)
            stopping["now"] = True

        opener = RaisingOpener(503)
        request = tg.urllib.request.Request("http://x", data=b"{}", method="POST")
        with mock.patch.object(tg, "sleep", sleeper):
            with self.assertRaises(tg.RequestFailed) as caught:
                tg.ask(
                    opener, request, "openai", 1, 5, should_stop=lambda: stopping["now"]
                )
        self.assertTrue(caught.exception.stopped)
        self.assertEqual(1, opener.calls)
        self.assertEqual(1, len(self.sleeps))

    def test_a_job_that_is_retrying_stops_when_its_own_failed_attempts_trip_the_spend_cap(
        self,
    ):
        self.fast()
        code, out, err = self.run_main(
            "--retries", "5", "--price-in", "1000", "--price-out", "1000",
            "--max-spend-usd", "0.003", base=self.base + "/always-503",
        )  # fmt: skip
        self.assertEqual(1, code)
        self.assertIn("spend cap", err)
        self.assertEqual(2, len(self.server.hits), "0.002 per failed attempt")
        self.assertEqual(1, len(self.sleeps))
        self.assertIn("failed: 0", out, "being stopped is not a failure of its own")

    # --- scripts2 #3: an odd reply must not lose the paid answer or end the run without a summary ---

    def test_a_reply_that_cannot_be_written_as_utf8_is_still_kept(self):
        code, _, _ = self.run_main(base=self.base + "/odd-reply")
        self.assertEqual(0, code)
        rows = self.replies()
        self.assertEqual(4, len(rows))
        self.assertEqual("ab\ud800cd", rows[0]["raw"])

    def test_a_failure_while_saving_a_reply_is_recorded_by_class_name_and_the_summary_prints(
        self,
    ):
        with mock.patch.object(
            tg, "encode_line", side_effect=RuntimeError("secret-looking text")
        ):
            code, out, err = self.run_main()
        self.assertEqual(1, code)
        self.assertIn("failed: 4 (last: RuntimeError)", out)
        self.assertIn(
            "tokens in/out: 400/200", out, "the paid replies are still counted"
        )
        self.assertNotIn("secret-looking", out + err)
        self.assertNotIn("Traceback", err)

    def test_a_scenario_file_the_script_cannot_use_is_refused_before_any_request(self):
        bad_lines = {
            "no input": '{"id": "s0", "split": "train", "teacher_prompt": "p"}',
            "no prompt": '{"id": "s0", "split": "train", "input": {}}',
            "no id": '{"split": "train", "input": {}, "teacher_prompt": "p"}',
            "not json": "not json",
            "not an object": "[1]",
        }
        for name, line in bad_lines.items():
            with self.subTest(name):
                with open(self.scenarios, "w", encoding="utf-8") as handle:
                    handle.write(line + "\n")
                code, _, err = self.run_main()
                self.assertEqual(2, code)
                self.assertIn("line 1", err)
                self.assertNotIn("Traceback", err)
        self.assertEqual([], self.server.hits)

    # --- scripts2 #4: lines that merely cannot be parsed must not make the replies file unreadable ---

    def test_corrupt_lines_in_the_replies_file_do_not_stop_a_resume(self):
        with open(self.out, "w", encoding="utf-8") as handle:
            handle.write("[" * 200000 + "]" * 200000 + "\n")  # RecursionError
            handle.write("1" * 6000 + "\n")  # ValueError: too many digits
            handle.write('{"id": "s0", "teacher": "model-a", "raw": "fine"}\n')
        code, out, _ = self.run_main()
        self.assertEqual(0, code)
        self.assertIn("to ask: 3", out)

    # --- scripts2 #6: a cap or a price that is not a sane number must not switch the cap off silently ---

    def test_non_finite_or_negative_caps_and_prices_are_refused(self):
        cases = [
            ("--max-spend-usd=nan", "--price-in=1", "--price-out=1"),
            ("--max-spend-usd=inf", "--price-in=1", "--price-out=1"),
            ("--max-spend-usd=-1", "--price-in=1", "--price-out=1"),
            ("--max-spend-usd=1", "--price-in=-1", "--price-out=1"),
            ("--max-spend-usd=1", "--price-in=1", "--price-out=nan"),
            ("--price-in=inf",),
        ]
        for case in cases:
            with self.subTest(case):
                code, _, err = self.run_main(*case)
                self.assertEqual(2, code)
                self.assertIn("finite", err)
        self.assertEqual([], self.server.hits)

    # --- scripts2 #10: host checks, Retry-After parsing, parallel writes ---

    def refused(self, url):
        with contextlib.redirect_stderr(io.StringIO()):
            with self.assertRaises(SystemExit) as caught:
                tg.check_base_url(url)
        self.assertEqual(2, caught.exception.code, url)

    def test_the_base_url_is_judged_by_its_real_host(self):
        for url in (
            "http://localhost@evil.example/v1",
            "http://127.0.0.1.evil.example/v1",
            "http://[::1]:8080/v1",
            "ftp://x/v1",
            "HTTP://api.example.com/v1",
            "http://localhost:99999/v1",
            "http://[::1/v1",
        ):
            with self.subTest(url):
                self.refused(url)

    def test_the_base_url_allows_https_and_http_only_for_the_two_local_hosts(self):
        self.assertEqual(
            "http://localhost:8080/v1", tg.check_base_url("http://localhost:8080/v1")
        )
        self.assertEqual(
            "http://127.0.0.1:9/v1", tg.check_base_url("http://127.0.0.1:9/v1/")
        )
        self.assertEqual(
            "https://api.example.com/v1",
            tg.check_base_url("https://api.example.com/v1"),
        )

    def test_retry_after_values_are_read_as_seconds_and_anything_odd_is_ignored(self):
        self.assertEqual(3.0, tg.parse_retry_after("3"))
        self.assertEqual(0.0, tg.parse_retry_after("0"))
        self.assertEqual(1.5, tg.parse_retry_after(" 1.5 "))
        for odd in (
            None,
            "",
            "soon",
            "-5",
            "nan",
            "inf",
            "Wed, 21 Oct 2015 07:28:00 GMT",
        ):
            with self.subTest(odd):
                self.assertIsNone(tg.parse_retry_after(odd))

    def test_four_workers_whose_replies_arrive_together_leave_one_whole_line_each(self):
        self.write_scenarios(12)
        self.server.barrier = threading.Barrier(4)
        code, out, _ = self.run_main("--workers", "4", base=self.base + "/rendezvous")
        self.assertEqual(0, code)
        self.assertFalse(
            self.server.barrier.broken,
            "every group of four requests was really in flight at the same moment",
        )
        with open(self.out, encoding="utf-8") as handle:
            lines = handle.read().split("\n")
        self.assertEqual("", lines[-1])
        rows = [json.loads(line) for line in lines[:-1]]
        self.assertEqual(
            sorted(f"s{i}" for i in range(12)), sorted(r["id"] for r in rows)
        )
        self.assertIn("ok: 12, failed: 0", out)
        self.assertIn("tokens in/out: 1200/600", out, "no count was lost")

    # --- review round 3, python3 #0: what urllib connects to must be what was checked ---

    def test_a_base_url_with_a_user_part_a_query_or_a_fragment_is_refused(self):
        for url in (
            "http://evil.example@localhost/v1",
            "http://evil.example\\@localhost/v1",
            "https://good.example:443@evil.example/v1",
            "https://user:secret@api.example.com/v1",
            "https://api.example.com/v1?key=1",
            "https://api.example.com/v1?",
            "https://api.example.com/v1#frag",
            "http://localhost:8080/v1#",
            "https:///v1",
            "https://api.example.com/v 1",
            "https://api.example.com/v1\n",
        ):
            with self.subTest(url):
                self.refused(url)

    def test_a_base_url_with_an_at_sign_after_the_host_is_still_fine(self):
        self.assertEqual(
            "https://api.example.com/v1/@me",
            tg.check_base_url("https://api.example.com/v1/@me"),
        )

    # --- python3 #1: a scenarios file or flag that would crash or misbehave is refused cleanly ---

    def test_a_scenario_row_with_an_unusable_split_or_text_is_refused_without_echoing_it(
        self,
    ):
        bad_lines = {
            "split is a list": '{"id": "s0", "split": ["train"], "input": {}, "teacher_prompt": "p"}',
            "split is a number": '{"id": "s0", "split": 3, "input": {}, "teacher_prompt": "p"}',
            "id has a lone surrogate": '{"id": "sekret\\ud800", "split": "train", "input": {}, "teacher_prompt": "p"}',
            "prompt has a lone surrogate": '{"id": "s0", "split": "train", "input": {}, "teacher_prompt": "sekret\\udfff"}',
        }
        for name, line in bad_lines.items():
            with self.subTest(name):
                with open(self.scenarios, "w", encoding="utf-8") as handle:
                    handle.write(line + "\n")
                code, out, err = self.run_main()
                self.assertEqual(2, code)
                self.assertIn("line 1", err)
                self.assertNotIn("Traceback", err)
                self.assertNotIn("sekret", out + err)
        self.assertEqual([], self.server.hits)

    def test_flags_that_would_misbehave_are_refused(self):
        for case in (
            ("--limit=-1",),
            ("--retries=-1",),
            ("--workers=0",),
            ("--max-tokens=0",),
            ("--timeout=0",),
            ("--timeout=nan",),
        ):
            with self.subTest(case):
                code, _, err = self.run_main(*case)
                self.assertEqual(2, code)
                self.assertIn(case[0].split("=")[0], err)
        self.assertEqual([], self.server.hits)

    def test_a_limit_of_zero_still_means_all(self):
        code, out, _ = self.run_main("--limit", "0")
        self.assertEqual(0, code)
        self.assertIn("to ask: 4", out)

    # --- python3 #2: only one run at a time may write a replies file ---

    def test_a_second_run_on_a_replies_file_that_is_in_use_sends_nothing(self):
        with open(self.out, "a", encoding="utf-8") as holder:
            fcntl.flock(holder.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
            code, _, err = self.run_main()
            self.assertEqual(2, code)
            self.assertIn("another run is writing this file", err)
            self.assertEqual([], self.server.hits)
            dry_code, dry_out, _ = self.run_main("--dry-run")
            self.assertEqual(0, dry_code, "looking is allowed while another run writes")
            self.assertIn("to ask: 4", dry_out)
        code, _, _ = self.run_main()
        self.assertEqual(0, code, "the lock is released when the other run ends")
        self.assertEqual(4, len(self.replies()))

    def test_what_another_run_finished_is_not_asked_again_after_the_lock_is_taken(self):
        real_plan = tg.plan_jobs
        calls = []

        def plan_then_let_another_run_finish(scenarios, models, out_path):
            jobs = real_plan(scenarios, models, out_path)
            calls.append(len(jobs))
            if (
                len(calls) == 1
            ):  # between the first look and the lock, another run answers everything
                self.write_replies(
                    [
                        {
                            "id": f"s{i}",
                            "teacher": "model-a",
                            "raw": "fine",
                            "prompt_sha": tg.prompt_sha(f"prompt {i}"),
                        }
                        for i in range(4)
                    ]
                )
            return jobs

        with mock.patch.object(tg, "plan_jobs", plan_then_let_another_run_finish):
            code, _, _ = self.run_main()
        self.assertEqual(0, code)
        self.assertEqual([4, 0], calls)
        self.assertEqual([], self.server.hits)


if __name__ == "__main__":
    unittest.main()
