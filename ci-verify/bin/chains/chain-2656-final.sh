#!/usr/bin/env bash
# #2656 at its head, stage B: the style gate, the kernel tests in four orders (reverse alphabetical, random, and two random orders of the classes and the methods),
# the shutdown e2e tests of the bootstrap module, and the e2e classes which the change affects (test/e2e), three times each.
# Everything goes through mvn-locked.sh, so only one Maven runs at a time. Output goes to scratch/chain-2656.
set -u
W=${W:-${CI_R}/wt/fix-1549}
B=${CI_R}/triage-2026-12/bin
O=${O:-${CI_R}/scratch/chain-2656}
mkdir -p "$O"; rm -f "$O"/style.* "$O"/kernel-* "$O"/e2e-* "$O"/summary-final.txt
cd "$W" || exit 1
MODS=kernel,bootstrap,test/e2e,registry-center/api,registry-center/provider/etcd,registry-center/provider/memory,registry-center/provider/nacos,registry-center/provider/zookeeper-curator
tests() { grep -a -E 'Tests run: [0-9]+, Failures: [0-9]+, Errors: [0-9]+, Skipped: [0-9]+$' "$1" | tail -1 | cut -c1-90; }
build() { grep -a -E 'BUILD (SUCCESS|FAILURE)' "$1" | tail -1; }
failed() { grep -a -E '^\[ERROR\] +[A-Za-z0-9]+(Test)?\.[a-zA-Z]+' "$1" | sed -e 's/^\[ERROR\] *//' | cut -c1-200 | sort -u | head -12; }
echo "head: $(git rev-parse --short=9 HEAD), uncommitted files: $(git status --short | wc -l)" > "$O/summary-final.txt"
$B/mvn-locked.sh "$O/style.log" -Pcheck -pl $MODS -am validate spotless:check checkstyle:check apache-rat:check > /dev/null 2>&1
echo "style: $(build "$O/style.log")" >> "$O/summary-final.txt"
grep -a -E '\[ERROR\] .*\.java|\[WARN\] .*\.java' "$O/style.log" | cut -c1-220 | head -8 >> "$O/summary-final.txt"
KERNEL=$(find kernel -name '*Test.java' -path '*src/test*' | sed 's#.*/##; s#\.java$##' | sort -u | paste -sd, -)
run_kernel() { # name, then extra arguments of Maven
  name=$1; shift
  $B/mvn-locked.sh "$O/kernel-$name.log" -pl kernel -am test "-Dtest=$KERNEL" -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=true "$@" > /dev/null 2>&1
  echo "kernel $name: $(tests "$O/kernel-$name.log") $(build "$O/kernel-$name.log") $(grep -a -o 'runOrder.random.seed=[0-9-]*' "$O/kernel-$name.log" | tail -1)" >> "$O/summary-final.txt"
  failed "$O/kernel-$name.log" >> "$O/summary-final.txt"
}
run_kernel reversealphabetical -Dsurefire.runOrder=reversealphabetical
run_kernel random -Dsurefire.runOrder=random
for seed in 7 20261224; do
  run_kernel junit-random-$seed '-Djunit.jupiter.testmethod.order.default=org.junit.jupiter.api.MethodOrderer$Random' '-Djunit.jupiter.testclass.order.default=org.junit.jupiter.api.ClassOrderer$Random' "-Djunit.jupiter.execution.order.random.seed=$seed"
done
E2E_FAMILY='RunningNodeOwnerE2ETest,FencingTokenE2ETest,AssignmentWithoutFenceE2ETest,ScheduleKeptShardingItemE2ETest,FailoverTakerSessionExpiredE2ETest,ZookeeperConnectionLossE2ETest,FailoverAfterReshardE2ETest,DynamicShardingInstanceOfflineE2ETest,ShutdownAfterLastFire*E2ETest,ScheduleExecutionTimeoutE2ETest,ScheduleFailedItemE2ETest,OneOffInstanceShutdownE2ETest,ScheduleInstanceShutdownE2ETest,JobLabelRoutingE2ETest,JobLabelFailoverE2ETest,FailoverOwnerReturnsE2ETest'
for i in 1 2 3; do
  $B/mvn-locked.sh "$O/e2e-shutdown-$i.log" -pl bootstrap -am test -Dtest='OneOffJobBootstrapShutdownCompletedRoundTest,OneOffJobBootstrapShutdownTest,ScheduleJobBootstrapTest,FailoverGracefulShutdownTest,JobBootstrapShutdownTest' -Dsurefire.failIfNoSpecifiedTests=false -Dspotless.check.skip=true -Dcheckstyle.skip=true -Drat.skip=true > /dev/null 2>&1
  echo "bootstrap shutdown run $i: $(tests "$O/e2e-shutdown-$i.log") $(build "$O/e2e-shutdown-$i.log"), lines of 'NullPointerException': $(grep -a -c 'NullPointerException' "$O/e2e-shutdown-$i.log")" >> "$O/summary-final.txt"
  failed "$O/e2e-shutdown-$i.log" >> "$O/summary-final.txt"
  $B/mvn-locked.sh "$O/e2e-family-$i.log" -pl test/e2e -am test "-Dtest=$E2E_FAMILY" -Dsurefire.failIfNoSpecifiedTests=false -Dspotless.check.skip=true -Dcheckstyle.skip=true -Drat.skip=true > /dev/null 2>&1
  echo "e2e family run $i: $(tests "$O/e2e-family-$i.log") $(build "$O/e2e-family-$i.log")" >> "$O/summary-final.txt"
  failed "$O/e2e-family-$i.log" >> "$O/summary-final.txt"
done
echo "uncommitted files at the end: $(git status --short | wc -l)" >> "$O/summary-final.txt"
echo DONE >> "$O/summary-final.txt"
