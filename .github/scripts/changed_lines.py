#!/usr/bin/env python3
"""Fail on ktlint findings in lines a change adds or edits (r51, P2 item 6).

ktlint runs over the whole scope (check-only); existing findings are reported but never block a change, because the
house style predates ktlint. A finding counts when its file:line is an added/edited line in `git diff BASE`.

    python3 .github/scripts/changed_lines.py --base <ref> --ktlint build/lint/ktlint.json
"""
import argparse, json, os, re, subprocess, sys

HUNK = re.compile(r"^@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@")


def changed_lines(diff_text):
    """{path: set(new-side line numbers added or edited)} from `git diff -U0` output."""
    out, path = {}, None
    for line in diff_text.splitlines():
        if line.startswith("+++ "):
            p = line[4:].strip()
            path = None if p == "/dev/null" else (p[2:] if p.startswith("b/") else p)
            continue
        m = HUNK.match(line)
        if m and path:
            start, count = int(m.group(1)), int(m.group(2) if m.group(2) is not None else 1)
            out.setdefault(path, set()).update(range(start, start + count))
    return out


def findings_on(changed, report):
    """ktlint JSON report entries whose line is in `changed`."""
    hits = []
    for f in report:
        path = os.path.normpath(f["file"]).replace(os.sep, "/")
        lines = changed.get(path)
        if not lines:
            continue
        for e in f.get("errors", []):
            if e["line"] in lines:
                hits.append((path, e["line"], e["column"], e["rule"], e["message"]))
    return sorted(hits)


def main(argv=None):
    a = argparse.ArgumentParser()
    a.add_argument("--base", required=True)
    a.add_argument("--ktlint", required=True)
    args = a.parse_args(argv)
    diff = subprocess.run(["git", "diff", "-U0", "--no-color", "--diff-filter=AMR", args.base, "--", "*.kt", "*.kts"],
                          check=True, capture_output=True, text=True).stdout
    report = json.load(open(args.ktlint))
    total = sum(len(f.get("errors", [])) for f in report)
    hits = findings_on(changed_lines(diff), report)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    lines = [f"### ktlint: {len(hits)} finding(s) in changed lines ({total} in the whole scope, not blocking)"]
    lines += [f"- `{p}:{l}:{c}` {r}: {m}" for p, l, c, r, m in hits[:200]]
    text = "\n".join(lines)
    print(text)
    if summary:
        with open(summary, "a") as s:
            s.write(text + "\n")
    for p, l, c, r, m in hits:
        print(f"::error file={p},line={l},col={c}::ktlint {r}: {m}")
    return 1 if hits else 0


if __name__ == "__main__":
    sys.exit(main())
