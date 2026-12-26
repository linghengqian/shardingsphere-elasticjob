"""Prints the summaries of a job and fails it on a failed build, a failed test, or a mutation which no test noticed."""
import glob
import re
import sys

kind, root = sys.argv[1:3]
problems = []
if 'unit' == kind or 'final' == kind:
    path = '%s/scratch/chain-2656/summary-%s.txt' % (root, kind)
    text = open(path, encoding='utf-8', errors='replace').read()
    print(text)
    for line in text.splitlines():
        if 'BUILD FAILURE' in line or re.search(r'(Failures|Errors): [1-9]', line):
            problems.append(line)
    if 'DONE' not in text.splitlines():
        problems.append('the chain did not finish')
    builds = len(re.findall(r'BUILD SUCCESS', text))
    if builds < (2 if 'unit' == kind else 11):
        problems.append('only %d successful builds' % builds)
else:
    files = glob.glob('%s/scratch/probe-cov/*mutations*.txt' % root)
    if not files:
        problems.append('no result file')
    for path in files:
        lines = open(path, encoding='utf-8', errors='replace').read().splitlines()
        print('\n'.join(lines))
        if 'DONE' not in lines:
            problems.append('the mutation run did not finish: ' + path)
        for line in lines:
            if 'did not apply' in line or re.search(r'[1-9]\d* compilation errors|compilation errors: [1-9]', line):
                problems.append(line)
            match = re.search(r'Tests run: \d+, Failures: (\d+), Errors: (\d+)', line)
            if 'running-node' not in path and match and '0' == match.group(1) == match.group(2):
                problems.append('SURVIVED: ' + line)
            if re.match(r'[^ :]+( / \S+)?: +\|', line):
                problems.append('NOT RUN: ' + line)
            if line.startswith('failing test count: 0'):
                problems.append('SURVIVED: ' + line)
if problems:
    print('PROBLEMS:')
    print('\n'.join(problems[:40]))
    sys.exit(1)
print('OK')
