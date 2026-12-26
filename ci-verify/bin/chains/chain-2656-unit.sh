#!/usr/bin/env bash
# #2656 at its head, stage A: the unit tests of the kernel and of the registry centers from a clean jacoco.exec, then the patch coverage against BASE.
# The head must be committed before it runs, as the patch coverage reads the commit. Output goes to scratch/chain-2656 (not /tmp, which WSL clears when it restarts).
set -u
W=${W:-${CI_R}/wt/fix-1549}
BASE=${BASE:-5b5912ba0}
B=${CI_R}/triage-2026-12/bin
O=${O:-${CI_R}/scratch/chain-2656}
mkdir -p "$O"; rm -f "$O"/unit.* "$O"/api.log "$O"/cov.txt "$O"/summary-unit.txt
cd "$W" || exit 1
tests() { grep -a -E 'Tests run: [0-9]+, Failures: [0-9]+, Errors: [0-9]+, Skipped: [0-9]+$' "$1" | tail -1 | cut -c1-90; }
build() { grep -a -E 'BUILD (SUCCESS|FAILURE)' "$1" | tail -1; }
failed() { grep -a -E '^\[ERROR\] +[A-Za-z0-9]+(Test)?\.[a-zA-Z]+' "$1" | sed -e 's/^\[ERROR\] *//' | cut -c1-200 | sort -u | head -12; }
echo "head: $(git rev-parse --short=9 HEAD), base: $BASE, uncommitted files: $(git status --short | wc -l)" > "$O/summary-unit.txt"
# the reports go as well: a module whose tests do not run keeps its old report, which the patch coverage would read
for m in api kernel registry-center/api registry-center/provider/etcd registry-center/provider/memory registry-center/provider/nacos registry-center/provider/zookeeper-curator; do rm -rf "$m/target/jacoco.exec" "$m/target/site/jacoco"; done
$B/mvn-locked.sh "$O/unit.log" -pl kernel,registry-center/api,registry-center/provider/etcd,registry-center/provider/memory,registry-center/provider/nacos,registry-center/provider/zookeeper-curator -am test \
  '-Dtest=org.apache.shardingsphere.elasticjob.kernel.**.*Test,org.apache.shardingsphere.elasticjob.reg.**.*Test,!EtcdRegistryCenterIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=true > /dev/null 2>&1
echo "unit: $(tests "$O/unit.log") $(build "$O/unit.log")" >> "$O/summary-unit.txt"
failed "$O/unit.log" >> "$O/summary-unit.txt"
# the tests of the api module are not matched by the pattern above, so they run alone: the patch coverage of the api module and the counts of its test classes come from this run
$B/mvn-locked.sh "$O/api.log" -pl api test -Dmaven.test.failure.ignore=true -Dspotless.check.skip=true -Dcheckstyle.skip=true -Drat.skip=true > /dev/null 2>&1
echo "api: $(tests "$O/api.log") $(build "$O/api.log")" >> "$O/summary-unit.txt"
failed "$O/api.log" >> "$O/summary-unit.txt"
python3 -I $B/patch-coverage.py "$W" "$BASE" HEAD > "$O/cov.txt" 2>&1
grep -n "TOTAL" -B1 -A14 "$O/cov.txt" | cut -c1-260 >> "$O/summary-unit.txt"
echo "uncommitted files at the end: $(git status --short | wc -l)" >> "$O/summary-unit.txt"
echo DONE >> "$O/summary-unit.txt"
