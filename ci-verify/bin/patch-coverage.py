#!/usr/bin/env python3
"""Patch coverage of a branch, from the JaCoCo reports which a local test run has written.

The upload of the upstream CI to Codecov is rate limited (HTTP 429, no repository token), so there is no Codecov comment on the pull requests.
JaCoCo reports the same lines which Codecov would: a line which has instructions is covered, partial (a branch is missed) or missed.

usage: python3 -I patch-coverage.py <worktree> <base> <head>
The reports must be those of a run of the tests of every module with changed production code, from a clean target/jacoco.exec.
"""
import re
import subprocess
import sys
import xml.etree.ElementTree as ET


def git(worktree, *args):
    return subprocess.run(["git", "-C", worktree, *args], check=True, capture_output=True, text=True, encoding="utf-8").stdout


def added_lines(worktree, base, head):
    out = git(worktree, "diff", "-U0", "--no-color", base, head, "--", "*/src/main/java/*.java")
    result, current = {}, None
    for line in out.splitlines():
        if line.startswith("+++ b/"):
            current = line[6:]
            result[current] = []
        elif line.startswith("+++ "):
            current = None
        elif line.startswith("@@") and current:
            match = re.match(r"@@ -\d+(?:,\d+)? \+(\d+)(?:,(\d+))? @@", line)
            start = int(match.group(1))
            count = int(match.group(2)) if match.group(2) is not None else 1
            result[current].extend(range(start, start + count))
    return result


def load_report(path):
    data = {}
    for package in ET.parse(path).getroot().iter("package"):
        for source_file in package.findall("sourcefile"):
            lines = {}
            for line in source_file.findall("line"):
                lines[int(line.get("nr"))] = (int(line.get("mi")), int(line.get("ci")), int(line.get("mb")), int(line.get("cb")))
            data[package.get("name") + "/" + source_file.get("name")] = lines
    return data


def classify(entry):
    missed_instructions, covered_instructions, missed_branches, covered_branches = entry
    if covered_instructions == 0:
        return "M"
    if missed_branches > 0:
        return "P"
    return "C"


def main():
    worktree, base, head = sys.argv[1:4]
    totals = {"C": 0, "P": 0, "M": 0}
    reports = {}
    details = []
    for path, numbers in sorted(added_lines(worktree, base, head).items()):
        module, _, relative = path.partition("/src/main/java/")
        if module not in reports:
            try:
                reports[module] = load_report(f"{worktree}/{module}/target/site/jacoco/jacoco.xml")
            except (OSError, ET.ParseError) as ex:
                reports[module] = None
                print(f"!! no JaCoCo report for module {module}: {ex}")
        report = reports[module]
        if report is None:
            continue
        lines = report.get(relative)
        if lines is None:
            print(f"!! {path}: the report has no source file of that name")
            continue
        counts = {"C": 0, "P": 0, "M": 0}
        source = git(worktree, "show", f"{head}:{path}").splitlines()
        for number in numbers:
            if number in lines:
                kind = classify(lines[number])
                counts[kind] += 1
                if kind != "C":
                    mi, ci, mb, cb = lines[number]
                    details.append((path, number, kind, f"mi={mi} ci={ci} mb={mb} cb={cb}", source[number - 1].strip()[:150]))
        for kind in totals:
            totals[kind] += counts[kind]
        instrumented = sum(counts.values())
        print(f"{path.replace('src/main/java/org/apache/shardingsphere/elasticjob/', '')}: {instrumented} lines, covered {counts['C']}, partial {counts['P']}, missed {counts['M']}")
    instrumented = sum(totals.values())
    if instrumented:
        print(f"TOTAL: {instrumented} instrumented added lines, covered {totals['C']}, partial {totals['P']}, missed {totals['M']}, patch coverage {100.0 * totals['C'] / instrumented:.2f} %")
    print("--- lines which are not fully covered (M = missed, P = partial) ---")
    for path, number, kind, branch_info, text in details:
        print(f"{kind} {path.rsplit('/', 1)[-1]}:{number} [{branch_info}] {text}")


main()
