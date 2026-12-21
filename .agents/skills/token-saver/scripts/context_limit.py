"""Sync the project auto-compaction limit from Codex's active window."""
import argparse
import json
import os
from pathlib import Path
import re
import sys
import tempfile
import uuid

ROOT = Path(__file__).resolve().parents[4]
CONFIG = ROOT / ".codex/config.toml"
LIMIT = re.compile(r"^(model_auto_compact_token_limit[ \t]*=[ \t]*)[0-9_]+([ \t]*(?:#.*)?)$", re.M)


def latest_window(path, model=None):
    # Bound work per hook, ignore partial writes and never emit transcript text.
    with path.open("rb") as stream:
        offset = max(0, stream.seek(0, 2) - 1024 * 1024)
        stream.seek(offset)
        lines = stream.read().splitlines()
    window = None
    for line in reversed(lines[1:] if offset else lines):
        if b'token_count' not in line and b'turn_context' not in line:
            continue
        try:
            record = json.loads(line)
        except (ValueError, UnicodeError):
            continue
        payload = record.get("payload") or {}
        if record.get("type") == "turn_context":
            if model and payload.get("model") != model:
                return None
            break  # Never reuse the previous turn's sample.
        if (window is None and record.get("type") == "event_msg"
                and payload.get("type") == "token_count" and payload.get("info")):
            window = payload["info"].get("model_context_window")
            if type(window) is not int or window < 2:
                return None
            if not model:
                break
    return window


def update(path, window, write):
    target = window * 7 // 10
    original = path.read_text()
    updated, count = LIMIT.subn(lambda m: f"{m[1]}{target}{m[2]}", original)
    if count != 1 or path.is_symlink():
        raise ValueError("expected one project limit")
    if write and updated != original:
        with tempfile.NamedTemporaryFile("w", dir=path.parent, delete=False) as out:
            out.write(updated)
        temp = Path(out.name)
        try:
            temp.chmod(path.stat().st_mode & 0o777)
            if path.read_text() != original:
                raise ValueError("configuration changed")
            temp.replace(path)
        finally:
            temp.unlink(missing_ok=True)
    return target


def session_path(event):
    sessions = Path(os.environ.get("CODEX_HOME") or Path.home() / ".codex") / "sessions"
    sid = str(uuid.UUID(event.get("session_id") or os.environ.get("CODEX_THREAD_ID", "")))
    if event.get("transcript_path"):
        path = Path(event["transcript_path"]).resolve()
        if sessions.resolve() in path.parents and path.name.endswith(sid + ".jsonl"):
            return path
        raise ValueError("unexpected transcript")
    return next(sessions.glob("*/*/*/*" + sid + ".jsonl"))


def main():
    parser = argparse.ArgumentParser()
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--hook", action="store_true")
    mode.add_argument("--sync", action="store_true")
    args = parser.parse_args()
    try:
        event = json.load(sys.stdin) if args.hook else {}
        if args.hook:
            cwd = Path(event["cwd"]).resolve()
            if event.get("agent_id") or (cwd != ROOT and ROOT not in cwd.parents):
                return
        window = latest_window(session_path(event), event.get("model"))
        if window is None:
            if not args.hook:
                sys.exit("当前轮尚无有效窗口样本，保留原配置")
            return
        target = update(CONFIG, window, args.sync or args.hook)
        if not args.hook:
            print(f"window={window} 70%={target} " + ("synced" if args.sync else "preview"))
    except (OSError, ValueError, KeyError, StopIteration, TypeError, AttributeError):
        if args.hook:
            print(json.dumps({"systemMessage": "token-saver 未能同步窗口，请检查会话样本及项目配置权限。"}))
        else:
            sys.exit("无法读取当前会话或同步项目配置")


if __name__ == "__main__":
    main()
