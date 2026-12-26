#!/bin/bash
# 用法: mutate-kept-e2e.sh <等待结束的 PID，0 表示不等>
# 在 wt/probe-cov（脱离头的临时工作区）上依次施加三个变异，每个变异跑一次 ScheduleKeptShardingItemE2ETest，记录它是否失败，然后还原。
# 结果写到 scratch/probe-cov/kept-e2e-mutations.txt，最后一行是 DONE。
R=${CI_R}
P=$R/wt/probe-cov; O=$R/scratch/probe-cov; B=$R/triage-2026-12/bin
HEAD_SHA=${HEAD_SHA:-8b831466e}
F=kernel/src/main/java/org/apache/shardingsphere/elasticjob/kernel/executor/ElasticJobExecutor.java
if [ "${1:-0}" != "0" ]; then while kill -0 "$1" 2>/dev/null; do sleep 15; done; fi
rm -f $O/kept-e2e-mutations.txt
echo "head $HEAD_SHA" >> $O/kept-e2e-mutations.txt
mutate() {  # $1 old, $2 new (python string literals, exact once)
  python3 -I - "$P/$F" "$1" "$2" <<'PY'
import sys
p, old, new = sys.argv[1:4]
s = open(p, encoding="utf-8").read()
assert s.count(old) == 1, (old, s.count(old))
open(p, "w", encoding="utf-8").write(s.replace(old, new))
PY
}
run_one() {  # $1 name, $2 old, $3 new
  git -C $P checkout -q -f --detach $HEAD_SHA
  mutate "$2" "$3" || { echo "$1: mutation did not apply" >> $O/kept-e2e-mutations.txt; return; }
  (cd $P && $B/mvn-locked.sh $O/kept-e2e-$1.log -pl test/e2e -am test -Dtest=ScheduleKeptShardingItemE2ETest -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=true -Dspotless.check.skip=true -Dcheckstyle.skip=true -Drat.skip=true > /dev/null 2>&1)
  echo "$1: $(grep -a -E 'Tests run:.*ScheduleKeptShardingItemE2ETest' $O/kept-e2e-$1.log | tail -1 | sed 's/.*Tests run/Tests run/' | cut -c1-120) | $(grep -a -c 'COMPILATION ERROR' $O/kept-e2e-$1.log) compilation errors" >> $O/kept-e2e-mutations.txt
}
run_one misfire-not-recorded "            jobFacade.setMisfire(misfiredItems);" "            // jobFacade.setMisfire(misfiredItems);"
run_one misfire-not-replayed "while (!isShuttingDown() && findKeptItems().isEmpty() && jobFacade.isExecuteMisfired(" "while (0 == 1 && !isShuttingDown() && findKeptItems().isEmpty() && jobFacade.isExecuteMisfired("
run_one running-node-released-at-timeout "                    getKeptExecutions().add(each);" "                    getKeptExecutions().add(each);
                    releaseRunningNode(each);"
git -C $P checkout -q -f --detach $HEAD_SHA
echo DONE >> $O/kept-e2e-mutations.txt
