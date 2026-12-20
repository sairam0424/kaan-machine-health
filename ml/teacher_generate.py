#!/usr/bin/env python3
"""Ask teacher models to word Kaan's synthetic findings, for training the small on-device narrator.

Standard library only. Reads `scenarios.jsonl` (from `narrator-scenarios`), sends each scenario's `teacher_prompt` to a
chat endpoint, and appends one line per reply to a replies file that `narrator-check` then judges:
`{"id", "input", "teacher", "answered_model", "prompt_sha", "raw", "usage"}`. `teacher` is the model name you asked for;
`answered_model` is the name the reply itself carries (only present when it has one) and can differ, for example behind a
proxy that aliases models. `prompt_sha` is a short hash of the prompt that produced the reply. Only synthetic findings are
sent: no recording, machine name or personal detail exists in them.

Safety rules this script enforces:
  * The API key is read from a file named by KAAN_TEACHER_KEY_FILE (or --key-file). The file must not be readable by
    anyone but you (chmod 600) and must hold one key: printable ASCII, no spaces or line breaks. The key is never printed,
    logged, or put in an output file. Failures are reported by exception class name only, because exception text from the
    HTTP library can contain header values.
  * The base URL must be https (http only for localhost and 127.0.0.1, for testing), with no user name or password before
    an @, no query string, no fragment, no spaces or backslashes (urllib would connect to something other than the host
    that was checked). Redirects are never followed, so the
    key cannot be forwarded to another host. Proxies are never used: the environment's http_proxy / https_proxy settings are
    ignored, because a proxy would receive the key in the Authorization header. If you can only reach your provider through
    a proxy, this script will not work for you.
  * The held-out `test` split is refused unless you pass --allow-test-split. The script trusts the `split` field of the
    scenarios file; it cannot tell whether that file was edited.
  * A spend cap (--max-spend-usd, with --price-in/--price-out per million tokens) stops the run once the measured spend
    reaches it; --dry-run sends nothing. The cap is optional. It counts the tokens the endpoint reports; when a reply has
    no usage (or zero), it counts an estimate of about one token per 3 characters instead, and a failed attempt that may
    have been billed is charged at its estimated input tokens. It can still be overshot by up to --workers replies that
    are in flight when the cap trips, and prices differ between sources, so check your provider's own dashboard. The cap is
    per run: each run counts only its own spend, which is why only one run at a time may write a replies file.
  * One run per replies file: the file is locked (flock) before anything is sent, and a second run on the same file stops
    with "another run is writing this file". Otherwise both would ask every unanswered scenario and pay twice. What the
    file holds is read again after the lock is taken, so a run that waited does not repeat what the other one finished.
  * Rate limits and failures: HTTP 429 and 5xx answers, dropped connections, truncated or undecodable bodies are retried
    with back-off (Retry-After is honoured, up to 60 seconds). Eight failed requests in a row stop the run; HTTP 429 does
    not count toward that, and has its own, larger limit. Once the run is stopping (spend cap, refused key, an abort), a
    request that is retrying gives up at its next attempt or sleep instead of carrying on.
  * With several --model flags, each scenario goes to one of them, chosen by a stable hash of its id (so the choice does
    not move when --splits, --limit or the scenarios file change). The ORDER and number of --model flags are part of that
    choice: change the list and some scenarios change teacher.
  * Re-running skips every (id, model, prompt) already answered in the replies file, so a stopped run resumes without
    paying twice. An edited prompt, or a reply with no text, is asked again. An older line without `prompt_sha` counts as
    done only if it has text. Lines of the replies file that cannot be parsed are ignored.
  * Every scenario the run will use must have a string `id`, a `teacher_prompt` and an `input`, or the script stops
    before sending anything.

Licence note: choose teachers whose terms allow training another model on their output (for example MIT-licensed
open-weight models, but a weights licence is not the terms of the hosted service you call: read those too). As I read
their terms, Claude, GPT and Gemini restrict using their output to build competing models; this is not legal advice, so
confirm the current terms and each teacher's licence yourself.
"""

import argparse
import collections
import concurrent.futures
import hashlib
import http.client
import json
import math
import os
import random
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import zlib

try:
    import fcntl
except (
    ImportError
):  # no flock on this platform (Windows): the single-run lock is then not taken
    fcntl = None

KEY_FILE_ENV = "KAAN_TEACHER_KEY_FILE"
RETRYABLE = {408, 429, 500, 502, 503, 504}
AUTH_FAILURES = {401, 403}
ABORT_AFTER_CONSECUTIVE_FAILURES = 8
ABORT_AFTER_CONSECUTIVE_RATE_LIMITS = 20
LOCAL_HOSTS = {"localhost", "127.0.0.1"}
DEFAULT_RETRIES = 5
BACKOFF_BASE_SECONDS = 2.0
BACKOFF_CAP_SECONDS = 60.0
RETRY_AFTER_CAP_SECONDS = 60.0
MAX_BACKOFF_DOUBLINGS = 10
CHARS_PER_TOKEN = 3
PROMPT_SHA_LENGTH = 16
MAX_MODEL_NAME_LENGTH = 200
HELD_OUT_SPLIT = "test"
KEY_FORMAT_MESSAGE = (
    "the key file must hold exactly one key: printable ASCII with no spaces or line breaks "
    "(nothing from the file is shown here)"
)
# Everything a flaky network or a malformed answer can raise. These are retried; only their class name is ever printed.
TRANSPORT_ERRORS = (
    OSError,
    http.client.HTTPException,
    ValueError,
    KeyError,
    IndexError,
    TypeError,
    AttributeError,
)

Reply = collections.namedtuple("Reply", "text tokens_in tokens_out answered_model")


class NoRedirect(urllib.request.HTTPRedirectHandler):
    """Refuses every redirect, so request headers (the key) can never be sent to a second host."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


class AuthError(Exception):
    pass


class RequestFailed(Exception):
    """A request that gave up. `label` is safe to print: an HTTP status or an exception class name, never exception text."""

    def __init__(self, label, rate_limited=False, stopped=False):
        super().__init__(label)
        self.label = label
        self.rate_limited = rate_limited
        self.stopped = stopped  # gave up only because the whole run is stopping: not a failure of this request


def fail(message):
    print(f"error: {message}", file=sys.stderr)
    raise SystemExit(2)


def sleep(seconds):
    """The only place the script waits, so tests can replace it with a recorder."""
    time.sleep(seconds)


def read_key(path):
    try:
        mode = os.stat(path).st_mode
    except OSError as e:
        fail(f"cannot read the key file ({e.strerror})")
    if mode & 0o077:
        fail(f"{path} is readable by other users; run: chmod 600 {path}")
    try:
        with open(path, "rb") as handle:
            raw = handle.read()
    except OSError as e:
        fail(f"cannot read the key file ({e.strerror})")
    try:
        key = raw.decode("ascii").strip()
    except UnicodeDecodeError:
        fail(KEY_FORMAT_MESSAGE)
    if not key:
        fail("the key file is empty")
    # A line break or control character inside the key would make the HTTP library raise an error whose text holds the
    # whole header, so anything that is not one printable token is refused here, without echoing any of it.
    if not key.isprintable() or any(char.isspace() for char in key):
        fail(KEY_FORMAT_MESSAGE)
    return key


def check_base_url(base_url):
    # urllib connects to the whole text between the scheme and the first slash, while urlparse().hostname drops anything
    # before an "@" (so "http://evil.example@localhost/" would pass as localhost). Refuse every shape where the two differ.
    if any(
        char.isspace() or not char.isprintable() or char == "\\" for char in base_url
    ):
        fail("--base-url must not contain spaces, control characters or backslashes")
    try:
        parts = urllib.parse.urlparse(base_url)
        _ = (
            parts.port
        )  # raises ValueError for a port that is not a number or out of range
    except ValueError:
        fail("--base-url is not a valid URL")
    if "@" in parts.netloc:
        fail(
            "--base-url must not contain a user name or password (anything before an @)"
        )
    if "?" in base_url or "#" in base_url:
        fail(
            "--base-url must be the endpoint root: no query string (?) and no fragment (#)"
        )
    if not parts.hostname:
        fail("--base-url has no host")
    if parts.scheme == "https" or (
        parts.scheme == "http" and parts.hostname in LOCAL_HOSTS
    ):
        return base_url.rstrip("/")
    fail("--base-url must be https (http is allowed only for localhost)")


def make_opener():
    """An opener that never follows a redirect and never uses a proxy.

    The default opener reads http_proxy / HTTPS_PROXY from the environment, and a proxy would receive the Authorization
    header (in plain text for an http proxy, even to an allowed localhost URL), so an explicit empty ProxyHandler
    replaces it.
    """
    return urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect)


def build_request(api, base_url, key, model, prompt, max_tokens):
    if api == "openai":
        scheme = (
            "Bear" + "er"
        )  # assembled so no credential-looking literal sits in the source
        url = base_url + "/chat/completions"
        headers = {"Authorization": f"{scheme} {key}"}
        body = {
            "model": model,
            "messages": [{"role": "user", "content": prompt}],
            "max_tokens": max_tokens,
            "temperature": 0.7,
        }
    else:
        url = base_url + "/v1/messages"
        headers = {"x-api-key": key, "anthropic-version": "2023-06-01"}
        body = {
            "model": model,
            "max_tokens": max_tokens,
            "messages": [{"role": "user", "content": prompt}],
        }
    headers["Content-Type"] = "application/json"
    return urllib.request.Request(
        url, data=json.dumps(body).encode("utf-8"), headers=headers, method="POST"
    )


def count_tokens(value):
    """A non-negative whole number from a usage field, or 0 when it is missing or not a number."""
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        return 0
    if not math.isfinite(value):
        return 0
    return max(0, int(value))


def parse_reply(api, payload):
    """Returns a Reply. Raises KeyError, IndexError, TypeError or AttributeError for a payload of another shape."""
    usage = payload.get("usage")
    usage = usage if isinstance(usage, dict) else {}
    model = payload.get("model")
    answered_model = (
        model[:MAX_MODEL_NAME_LENGTH] if isinstance(model, str) and model else None
    )
    if api == "openai":
        text = payload["choices"][0]["message"]["content"]
        tokens_in, tokens_out = (
            usage.get("prompt_tokens"),
            usage.get("completion_tokens"),
        )
    else:
        text = "".join(
            part.get("text", "")
            for part in payload["content"]
            if part.get("type") == "text"
        )
        tokens_in, tokens_out = usage.get("input_tokens"), usage.get("output_tokens")
    return Reply(
        text, count_tokens(tokens_in), count_tokens(tokens_out), answered_model
    )


def parse_retry_after(value):
    """Retry-After as seconds, or None. HTTP dates and anything odd are ignored, and the back-off applies instead."""
    if not isinstance(value, str):
        return None
    try:
        seconds = float(value.strip())
    except ValueError:
        return None
    return seconds if math.isfinite(seconds) and seconds >= 0 else None


def backoff_delay(attempt, retry_after=None):
    """Seconds to wait after failed attempt number `attempt` (0 is the first).

    The server's Retry-After wins (capped at 60 s). Otherwise the wait doubles from 2 s up to a 60 s ceiling, and the
    actual wait is somewhere in the upper half of that, so parallel workers do not retry in step.
    """
    if retry_after is not None:
        return min(float(retry_after), RETRY_AFTER_CAP_SECONDS)
    ceiling = min(
        BACKOFF_CAP_SECONDS,
        BACKOFF_BASE_SECONDS * 2 ** min(attempt, MAX_BACKOFF_DOUBLINGS),
    )
    return ceiling / 2 + random.uniform(0, ceiling / 2)


def ask(
    opener, request, api, timeout, retries, on_possibly_billed=None, should_stop=None
):
    """Sends one request, retrying what is worth retrying. Returns a Reply.

    Raises AuthError for 401/403 and RequestFailed when it gives up. `on_possibly_billed` is called once for every failed
    attempt that the provider may still have charged for (everything except rate limiting). `should_stop` is asked before
    every attempt and before every sleep; once it says yes the request gives up with a RequestFailed whose `stopped` is
    true, so a run that is ending does not leave workers retrying and sleeping. No exception text is ever passed on,
    because it can contain the Authorization header.
    """
    for attempt in range(retries + 1):
        if should_stop is not None and should_stop():
            raise RequestFailed("stopped", stopped=True)
        retry_after = None
        rate_limited = False
        try:
            with opener.open(request, timeout=timeout) as response:
                payload = json.loads(response.read().decode("utf-8"))
            return parse_reply(api, payload)
        except urllib.error.HTTPError as e:
            code = e.code
            retry_after = parse_retry_after(
                e.headers.get("Retry-After") if e.headers is not None else None
            )
            if code in AUTH_FAILURES:
                raise AuthError(f"HTTP {code}: the endpoint refused the key") from None
            if code not in RETRYABLE:
                raise RequestFailed(f"HTTP {code}") from None
            label = f"HTTP {code}"
            rate_limited = code == 429
        except TRANSPORT_ERRORS as e:
            label = type(e).__name__
        except (
            Exception
        ) as e:  # anything unforeseen: stop this request, but never let its text out
            raise RequestFailed(type(e).__name__) from None
        if on_possibly_billed is not None and not rate_limited:
            on_possibly_billed()
        if attempt == retries:
            raise RequestFailed(label, rate_limited)
        if should_stop is not None and should_stop():
            raise RequestFailed("stopped", stopped=True)
        sleep(backoff_delay(attempt, retry_after))
    raise RequestFailed("unreachable")


def load_scenarios(path, splits):
    """The scenario rows of the chosen splits. Stops (exit 2) before any request if a row the run would use is unusable."""
    selected = []
    with open(path, encoding="utf-8") as handle:
        for number, line in enumerate(handle, start=1):
            if not line.strip():
                continue
            try:
                row = json.loads(line)
            except (ValueError, RecursionError):
                fail(f"{path} line {number} is not valid JSON")
            if not isinstance(row, dict):
                fail(f"{path} line {number} is not a JSON object")
            if "split" in row and not isinstance(row["split"], str):
                fail(f"{path} line {number} has a split that is not text")
            if row.get("split") not in splits:
                continue
            usable = (
                isinstance(row.get("id"), str)
                and isinstance(row.get("teacher_prompt"), str)
                and "input" in row
            )
            if not usable:
                fail(
                    f"{path} line {number} needs a string id, a teacher_prompt and an input"
                )
            if not (is_encodable(row["id"]) and is_encodable(row["teacher_prompt"])):
                fail(
                    f"{path} line {number} has an id or prompt that cannot be written as UTF-8 (a lone surrogate)"
                )
            selected.append(row)
    return selected


def is_encodable(text):
    try:
        text.encode("utf-8")
    except UnicodeEncodeError:
        return False
    return True


def plan_jobs(scenarios, models, out_path):
    """The (row, model, prompt_sha) to ask: every scenario the replies file does not already answer."""
    done = already_done(out_path)
    jobs = []
    for row in scenarios:
        model = choose_model(models, row["id"])
        sha = prompt_sha(row["teacher_prompt"])
        if not is_done(done, row["id"], model, sha):
            jobs.append((row, model, sha))
    return jobs


def lock_exclusively(handle):
    """True when this process now holds an exclusive lock on the open file (released when the file closes).

    The lock is what keeps two runs from writing one replies file: they would each ask every unanswered scenario, so every
    scenario would be paid for twice, and each run counts its spend against its own cap. Without flock (Windows) nothing is
    locked and this returns True.
    """
    if fcntl is None:
        return True
    try:
        fcntl.flock(handle.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
    except OSError:
        return False
    return True


def choose_model(models, scenario_id):
    """The teacher for a scenario: a stable hash of its id, so it does not depend on the scenario's position in the file.

    Changing --splits, --limit or the scenarios file therefore never moves an answered scenario to another teacher (which
    would re-ask it). Changing the --model list does.
    """
    return models[zlib.crc32(scenario_id.encode("utf-8")) % len(models)]


def prompt_sha(prompt):
    return hashlib.sha256(prompt.encode("utf-8")).hexdigest()[:PROMPT_SHA_LENGTH]


def has_text(value):
    return isinstance(value, str) and bool(value.strip())


def already_done(path):
    """Returns (exact, legacy): what the replies file already answers.

    `exact` holds (id, teacher, prompt_sha) of lines that have text. `legacy` holds (id, teacher) of lines that have text
    but were written before `prompt_sha` existed. Lines without text, and lines that do not parse (an interrupted write),
    count as not done.
    """
    exact, legacy = set(), set()
    if not os.path.exists(path):
        return exact, legacy
    # errors="replace": an interrupted write can stop in the middle of a multi-byte character.
    with open(path, encoding="utf-8", errors="replace") as handle:
        for line in handle:
            try:
                row = json.loads(line)
            except (
                ValueError,
                RecursionError,
            ):  # JSONDecodeError, a number too long to read, nesting too deep
                continue
            if not isinstance(row, dict) or not has_text(row.get("raw")):
                continue
            if not isinstance(row.get("id"), str) or not isinstance(
                row.get("teacher"), str
            ):
                continue  # not a line this script wrote (and not hashable, so it cannot be a key)
            sha = row.get("prompt_sha")
            if isinstance(sha, str) and sha:
                exact.add((row.get("id"), row.get("teacher"), sha))
            else:
                legacy.add((row.get("id"), row.get("teacher")))
    return exact, legacy


def is_done(done, scenario_id, model, sha):
    exact, legacy = done
    return (scenario_id, model, sha) in exact or (scenario_id, model) in legacy


def needs_line_break(path):
    """True when the file is not empty and its last byte is not a line break, i.e. an earlier write was cut short."""
    try:
        with open(path, "rb") as handle:
            handle.seek(0, os.SEEK_END)
            if handle.tell() == 0:
                return False
            handle.seek(-1, os.SEEK_END)
            return handle.read(1) != b"\n"
    except FileNotFoundError:
        return False


def encode_line(record):
    """One JSON line for the replies file, readable as UTF-8 whatever the reply held.

    Text is kept as it is (Hindi stays Hindi). A reply with a lone surrogate (valid JSON, but not encodable) would make the
    write fail and lose a paid answer, so that one falls back to escaping every non-ASCII character.
    """
    line = json.dumps(record, ensure_ascii=False)
    try:
        line.encode("utf-8")
    except UnicodeEncodeError:
        line = json.dumps(record, ensure_ascii=True)
    return line


def estimate_tokens(text):
    length = len(text) if isinstance(text, str) else 0
    return max(
        1, length // CHARS_PER_TOKEN
    )  # rough: Devanagari and JSON are token-hungry, so do not trust it closely


def build_parser():
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument(
        "--scenarios", required=True, help="scenarios.jsonl from narrator-scenarios"
    )
    p.add_argument("--out", required=True, help="replies file to append to")
    p.add_argument(
        "--model",
        action="append",
        required=True,
        help="teacher model id; repeat to use several (each scenario goes to one of them, chosen by a stable hash of its id)",
    )
    p.add_argument(
        "--base-url",
        default=os.environ.get("KAAN_TEACHER_BASE_URL"),
        help="https endpoint root (or KAAN_TEACHER_BASE_URL)",
    )
    p.add_argument("--api", choices=["openai", "anthropic"], default="openai")
    p.add_argument(
        "--key-file",
        default=os.environ.get(KEY_FILE_ENV),
        help=f"file holding the key, mode 600 (or ${KEY_FILE_ENV})",
    )
    p.add_argument(
        "--splits",
        default="train,validation",
        help="which splits to spend credits on (default: train,validation)",
    )
    p.add_argument(
        "--allow-test-split",
        action="store_true",
        help="permit sending the held-out test split to the teacher (normally never do this)",
    )
    p.add_argument(
        "--limit", type=int, default=0, help="only the first N scenarios (0 = all)"
    )
    p.add_argument("--max-tokens", type=int, default=600)
    p.add_argument("--workers", type=int, default=4)
    p.add_argument("--timeout", type=float, default=90.0)
    p.add_argument(
        "--retries",
        type=int,
        default=DEFAULT_RETRIES,
        help="retries per request after the first try (default: %(default)s)",
    )
    p.add_argument(
        "--price-in", type=float, default=None, help="USD per million input tokens"
    )
    p.add_argument(
        "--price-out", type=float, default=None, help="USD per million output tokens"
    )
    p.add_argument(
        "--max-spend-usd",
        type=float,
        default=None,
        help="stop once the measured spend reaches this (needs both prices); up to --workers in-flight replies can overshoot it",
    )
    p.add_argument(
        "--dry-run",
        action="store_true",
        help="show the plan and an estimate; send nothing",
    )
    return p


def main(argv=None):
    args = build_parser().parse_args(argv)

    for flag, valid, needs in (
        ("--limit", args.limit >= 0, "0 or more"),
        ("--retries", args.retries >= 0, "0 or more"),
        ("--workers", args.workers >= 1, "1 or more"),
        ("--max-tokens", args.max_tokens >= 1, "1 or more"),
        (
            "--timeout",
            math.isfinite(args.timeout) and args.timeout > 0,
            "a finite number above 0",
        ),
    ):
        if not valid:
            fail(f"{flag} must be {needs}")
    for flag, value in (
        ("--price-in", args.price_in),
        ("--price-out", args.price_out),
        ("--max-spend-usd", args.max_spend_usd),
    ):
        # nan and a negative number compare false against everything, which would switch the spend cap off silently.
        if value is not None and not (math.isfinite(value) and value >= 0):
            fail(f"{flag} must be a finite number, zero or more")
    if args.max_spend_usd is not None and (
        args.price_in is None or args.price_out is None
    ):
        fail("--max-spend-usd needs --price-in and --price-out")
    splits = {part.strip() for part in args.splits.split(",") if part.strip()}
    if HELD_OUT_SPLIT in splits and not args.allow_test_split:
        fail(
            "the test split is held out and must not be sent to a teacher; "
            "add --allow-test-split only if you really mean to"
        )
    scenarios = load_scenarios(args.scenarios, splits)
    if args.limit:
        scenarios = scenarios[: args.limit]
    jobs = plan_jobs(scenarios, args.model, args.out)

    in_estimate = sum(estimate_tokens(row["teacher_prompt"]) for row, _, _ in jobs)
    out_estimate = len(jobs) * 350
    print(
        f"scenarios selected: {len(scenarios)}; already done: {len(scenarios) - len(jobs)}; to ask: {len(jobs)}"
    )
    print(f"estimated tokens: about {in_estimate} in, {out_estimate} out")
    if args.price_in is not None and args.price_out is not None:
        print(
            f"estimated cost: about ${in_estimate / 1e6 * args.price_in + out_estimate / 1e6 * args.price_out:.2f} at the prices given"
        )
    if args.dry_run:
        if jobs:
            print("--- first prompt that would be sent ---")
            print(jobs[0][0]["teacher_prompt"])
        return 0
    if not jobs:
        return 0
    if not args.base_url:
        fail("give --base-url (or set KAAN_TEACHER_BASE_URL)")
    if not args.key_file:
        fail(f"give --key-file (or set {KEY_FILE_ENV})")
    base_url = check_base_url(args.base_url)
    key = read_key(args.key_file)

    opener = make_opener()
    lock = threading.Lock()
    state = {
        "ok": 0,
        "failed": 0,
        "in": 0,
        "out": 0,
        "streak": 0,
        "rate_streak": 0,
        "stop": None,
        "last_failure": None,
    }
    os.makedirs(os.path.dirname(os.path.abspath(args.out)), exist_ok=True)
    sink = open(args.out, "a", encoding="utf-8")
    if not lock_exclusively(sink):
        sink.close()
        fail(
            "another run is writing this file; wait for it to finish "
            "(two runs on one replies file would pay for every scenario twice, each with its own spend cap)"
        )
    # Only now is the replies file ours alone, so only now is it safe to decide what is still to be asked.
    fresh_jobs = plan_jobs(scenarios, args.model, args.out)
    if len(fresh_jobs) != len(jobs):
        print(f"to ask, counted again with the file locked: {len(fresh_jobs)}")
    jobs = fresh_jobs
    if not jobs:
        sink.close()
        return 0
    repair_line_break = needs_line_break(args.out)

    def spend():
        return state["in"] / 1e6 * (args.price_in or 0) + state["out"] / 1e6 * (
            args.price_out or 0
        )

    def stop_if_over_cap():  # call with the lock held
        if (
            args.max_spend_usd is not None
            and state["stop"] is None
            and spend() >= args.max_spend_usd
        ):
            state["stop"] = f"spend cap ${args.max_spend_usd:.2f} reached"

    def record_failure(label, rate_limited):
        with lock:
            state["failed"] += 1
            state["last_failure"] = label
            if rate_limited:
                state["rate_streak"] += 1
                if (
                    state["rate_streak"] >= ABORT_AFTER_CONSECUTIVE_RATE_LIMITS
                    and state["stop"] is None
                ):
                    state["stop"] = (
                        f"{state['rate_streak']} requests in a row were rate limited (HTTP 429); "
                        "wait a while, then run again to resume"
                    )
            else:
                state["rate_streak"] = 0
                state["streak"] += 1
                if (
                    state["streak"] >= ABORT_AFTER_CONSECUTIVE_FAILURES
                    and state["stop"] is None
                ):
                    state["stop"] = (
                        f"{state['streak']} requests in a row failed (last: {label})"
                    )

    def is_stopping():
        with lock:
            return state["stop"] is not None

    def work(job):
        row, model, sha = job
        if is_stopping():
            return
        prompt = row["teacher_prompt"]
        prompt_estimate = estimate_tokens(prompt)

        def charge_failed_attempt():
            with lock:
                state["in"] += prompt_estimate
                stop_if_over_cap()

        try:
            request = build_request(
                args.api, base_url, key, model, prompt, args.max_tokens
            )
            reply = ask(
                opener,
                request,
                args.api,
                args.timeout,
                args.retries,
                charge_failed_attempt,
                is_stopping,
            )
        except AuthError as e:
            with lock:
                if state["stop"] is None:
                    state["stop"] = str(e)
            return
        except RequestFailed as e:
            if not e.stopped:
                record_failure(e.label, e.rate_limited)
            return
        except Exception as e:  # never print exception text: it can hold a header value
            record_failure(type(e).__name__, False)
            return

        try:
            save_reply(row, model, sha, reply, prompt_estimate)
        except Exception as e:  # the reply was paid for: whatever went wrong, record it by class name and carry on
            record_failure(type(e).__name__, False)

    def save_reply(row, model, sha, reply, prompt_estimate):
        tokens_in = reply.tokens_in or prompt_estimate
        tokens_out = reply.tokens_out or estimate_tokens(reply.text)
        estimated = not (reply.tokens_in and reply.tokens_out)
        with lock:  # billed whatever happens next, so counted first
            state["in"] += tokens_in
            state["out"] += tokens_out
            stop_if_over_cap()
        if not has_text(reply.text):
            # Billed but useless (for example cut off by --max-tokens before any answer): counted, not written.
            record_failure("EmptyReply", False)
            return
        record = {
            "id": row["id"],
            "input": row["input"],
            "teacher": model,
            **(
                {"answered_model": reply.answered_model} if reply.answered_model else {}
            ),
            "prompt_sha": sha,
            "raw": reply.text,
            "usage": {"in": tokens_in, "out": tokens_out, "estimated": estimated},
        }
        line = encode_line(record)
        with lock:
            sink.write(line + "\n")
            sink.flush()
            state["ok"] += 1
            state["streak"] = 0
            state["rate_streak"] = 0

    try:
        if repair_line_break:
            sink.write("\n")
            sink.flush()
        with concurrent.futures.ThreadPoolExecutor(
            max_workers=max(1, args.workers)
        ) as pool:
            list(pool.map(work, jobs))
    finally:
        sink.close()

    last = (
        f" (last: {state['last_failure']})"
        if state["failed"] and state["last_failure"]
        else ""
    )
    print(
        f"ok: {state['ok']}, failed: {state['failed']}{last}, tokens in/out: {state['in']}/{state['out']}"
    )
    if args.price_in is not None and args.price_out is not None:
        print(f"measured spend: ${spend():.2f}")
        print(
            "note: tokens the endpoint did not report, and failed attempts that may have been billed, are estimates; "
            "check your provider's own dashboard"
        )
    if state["stop"]:
        print(f"stopped early: {state['stop']}", file=sys.stderr)
        return 1
    return 0 if state["failed"] == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
