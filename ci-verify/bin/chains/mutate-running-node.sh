#!/bin/bash
# 用法: HEAD_SHA=<提交> mutate-running-node.sh
# 在 wt/probe-cov（脱离头的临时工作区）上同时撤销“running 节点修复”的三处（ExecutionService 的先删后建、内存注册中心的 ephemeral 标记、Nacos 的 removeIfEquals），
# 跑受影响的四个测试类，记录失败的用例，然后还原。结果写到 scratch/probe-cov/running-node-mutations.txt，最后一行是 DONE。
R=${CI_R}
P=$R/wt/probe-cov; O=$R/scratch/probe-cov; B=$R/triage-2026-12/bin
HEAD_SHA=${HEAD_SHA:?HEAD_SHA is required}
OUT=$O/running-node-mutations.txt
rm -f $OUT
echo "head $HEAD_SHA" >> $OUT
git -C $P checkout -q -f --detach $HEAD_SHA
python3 -I $B/chains/mutate-running-node.py $P >> $OUT 2>&1 || { echo "mutation did not apply" >> $OUT; git -C $P checkout -q -f --detach $HEAD_SHA; echo DONE >> $OUT; exit 1; }
(cd $P && $B/mvn-locked.sh $O/running-node-mutated.log -pl test/e2e,registry-center/provider/memory,registry-center/provider/nacos -am test -Dtest=ExecutionServiceTest,MemoryRegistryCenterCompareAndSetTest,NacosRegistryCenterTest,RunningNodeOwnerE2ETest -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=true -Dspotless.check.skip=true -Dcheckstyle.skip=true -Drat.skip=true > /dev/null 2>&1)
echo "compilation errors: $(grep -a -c 'COMPILATION ERROR' $O/running-node-mutated.log)" >> $OUT
grep -a -E 'Tests run:.*(ExecutionServiceTest|MemoryRegistryCenterCompareAndSetTest|NacosRegistryCenterTest|RunningNodeOwnerE2ETest)$' $O/running-node-mutated.log | sed 's/^\[[A-Z]*\] //' | cut -c1-200 >> $OUT
grep -a -E "^\[ERROR\] +(ExecutionServiceTest|MemoryRegistryCenterCompareAndSetTest|NacosRegistryCenterTest|RunningNodeOwnerE2ETest)\.[A-Za-z0-9_]+" $O/running-node-mutated.log | sed 's/\[ERROR\] */   failing: /' | cut -c1-220 | sort -u >> $OUT
echo "failing test count: $(grep -a -E '^\[ERROR\] +(ExecutionServiceTest|MemoryRegistryCenterCompareAndSetTest|NacosRegistryCenterTest|RunningNodeOwnerE2ETest)\.[A-Za-z0-9_]+' $O/running-node-mutated.log | sed 's/\[ERROR\] *//; s/:[0-9].*//' | sort -u | wc -l)" >> $OUT
git -C $P checkout -q -f --detach $HEAD_SHA
echo DONE >> $OUT
