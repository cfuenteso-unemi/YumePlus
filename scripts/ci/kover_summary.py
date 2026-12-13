#!/usr/bin/env python3
"""r52 B1: Markdown summary of a Kover (JaCoCo-format) XML report: totals and the 15 largest uncovered packages."""
import sys
import xml.etree.ElementTree as ET


def counters(node):
    return {c.get("type"): (int(c.get("missed")), int(c.get("covered"))) for c in node.findall("counter")}


def pct(m, c):
    return f"{100.0 * c / (m + c):.1f}%" if m + c else "n/a"


def main(path):
    root = ET.parse(path).getroot()
    tot = counters(root)
    print("## Unit-test coverage (phone app, Kover)\n")
    print("| Counter | Covered | Missed | Coverage |\n|---|---:|---:|---:|")
    for t in ("LINE", "BRANCH", "INSTRUCTION", "METHOD", "CLASS"):
        if t in tot:
            m, c = tot[t]
            print(f"| {t.lower()} | {c} | {m} | {pct(m, c)} |")
    rows = []
    for p in root.findall("package"):
        m, c = counters(p).get("LINE", (0, 0))
        rows.append((m, c, p.get("name").replace("/", ".")))
    rows.sort(reverse=True)
    print("\nLargest uncovered packages (lines):\n\n| Package | Missed | Coverage |\n|---|---:|---:|")
    for m, c, n in rows[:15]:
        print(f"| `{n}` | {m} | {pct(m, c)} |")
    print("\nReport only; no threshold is enforced.")


if __name__ == "__main__":
    main(sys.argv[1])
