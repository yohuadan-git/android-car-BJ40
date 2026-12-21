"""Run the project's Gradle checks and bound the output sent to Codex."""

import re
import subprocess
import sys
import tempfile
from collections import deque
from pathlib import Path

ERROR = re.compile(
    r"^e: |\berror[: ]| FAILED$|^Caused by:|^Execution failed|tests? failed", re.I
)
WARNING = re.compile(r"^w: |\bwarning:|^Deprecated Gradle features", re.I)
TASK = re.compile(
    r"^> Task :\S*:(?:test\w*UnitTest|lint(?:Debug|Release)?|assemble\w*|connected\w*AndroidTest)\b"
)
RESULT = re.compile(r"^(?:BUILD (?:SUCCESSFUL|FAILED)|\d+ actionable tasks?:)")


def summarize(log, status):
    tasks, errors, warnings = {}, {}, {}
    tail = deque(maxlen=8)
    context = 0
    count = 0
    for count, raw in enumerate(log, 1):
        line = raw.strip()
        if not line:
            continue
        tail.append(line)
        if TASK.match(line) or RESULT.match(line):
            tasks[line] = None
        if line == "* What went wrong:":
            context = 6
        if context or ERROR.search(line):
            if len(errors) < 16:
                errors[line] = None
            context = max(0, context - 1)
        elif WARNING.search(line) and len(warnings) < 3:
            warnings[line] = None

    lines = list(errors) + list(warnings)
    if status and not errors:
        lines.extend(tail)
    lines.extend(tasks)
    for line in dict.fromkeys(lines):
        print(line if len(line) <= 320 else line[:240] + " … " + line[-70:])
    print(f"Gradle exit={status} | {count} lines")
    return bool(status or errors or warnings or not tasks)


def main(args):
    if not args:
        sys.exit("Usage: gradle_summary.py <Gradle tasks and options>")
    with tempfile.NamedTemporaryFile(prefix="gradle-", suffix=".log", delete=False) as log:
        path = Path(log.name)
        try:
            status = subprocess.run(
                ["./gradlew", "--console=plain", *args],
                stdout=log,
                stderr=subprocess.STDOUT,
            ).returncode
        except OSError as exc:
            path.unlink()
            sys.exit(str(exc))
    with path.open(encoding="utf-8", errors="replace") as source:
        keep = summarize(source, status)
    if keep:
        print(f"Log: {path}")
    else:
        path.unlink()
    return status if status >= 0 else 128 - status


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
