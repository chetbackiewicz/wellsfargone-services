#!/usr/bin/env python3
"""Summarize one service's Surefire XML reports as Markdown.

Prints the total test count and time, the slowest tests, failures, and flaky tests
(tests that failed and then passed on a Surefire rerun, see rerunFailingTestsCount).

Usage: scripts/test-report.py <service> [top-n]
"""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def seconds(value):
    # Surefire may group thousands with commas, e.g. "1,234.5".
    return float((value or "0").replace(",", ""))


def main(argv):
    if len(argv) < 2:
        print(__doc__.strip().splitlines()[-1], file=sys.stderr)
        return 2
    service = argv[1]
    top = int(argv[2]) if len(argv) > 2 else 10
    reports = sorted((Path(__file__).resolve().parent.parent / service / "target" / "surefire-reports").glob("TEST-*.xml"))
    if not reports:
        print(f"### {service}: no Surefire reports found")
        return 0

    cases, failed, flaky, total_time = [], [], [], 0.0
    for report in reports:
        suite = ET.parse(report).getroot()
        total_time += seconds(suite.get("time"))
        for case in suite.iter("testcase"):
            name = f"{case.get('classname')}.{case.get('name')}"
            cases.append((seconds(case.get("time")), name))
            if case.find("failure") is not None or case.find("error") is not None:
                failed.append(name)
            if case.find("flakyFailure") is not None or case.find("flakyError") is not None:
                flaky.append(name)

    print(f"### {service} tests")
    print()
    print(f"{len(cases)} tests in {total_time:.2f} s, {len(failed)} failed, {len(flaky)} flaky (passed on rerun)")
    print()
    print(f"| Slowest {min(top, len(cases))} | Time (s) |")
    print("| --- | ---: |")
    for time, name in sorted(cases, reverse=True)[:top]:
        print(f"| `{name}` | {time:.3f} |")
    for title, names in (("Failed", failed), ("Flaky", flaky)):
        if names:
            print()
            print(f"**{title}:**")
            for name in names:
                print(f"- `{name}`")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
