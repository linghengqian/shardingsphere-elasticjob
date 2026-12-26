#!/bin/bash
# 用法: HEAD_SHA=<提交> mutate-fence-token.sh
# 在 wt/probe-cov（脱离头的临时工作区）上对 #2656 的栅栏逻辑逐个施加变异，各跑相关测试，记录失败的用例，然后还原。
#  M1 ExecutionContextService 读作业级令牌（旧做法）      M2 错过重执行不再重读令牌
#  M3 retainReadyShardingContexts 丢掉令牌                M4 执行器创建执行时不取分片项的令牌
#  M5 分片在读栅栏之前取令牌                              M6 栅栏盲写代替按原值改写
#  M7 栅栏改写失败后仍继续写分片结果                      M8 ItemFence.read 读实例节点后不再读栅栏
#  M9 故障转移领取在读栅栏之前取令牌                      M10 分片写完不读回
#  M11 栅栏改写失败后不置分片标志                         M12 分片事务失败后不置分片标志
#  M13 读回不比对实例节点                                 M14 领取不查故障转移标记还在不在
#  M15 领取写完节点后不复读栅栏                           M16 只在栅栏指向自己时归还（旧做法）
#  M17 没人分到的项不写墓碑                               M18 重分片又删掉栅栏
#  M19 缩容掉的分片项不删故障转移标记                     M20 分片不写 fenced 标记
#  M21 执行前检查不认旧版本做的分配                       M22 轮转读方不看栅栏是否过期
#  M23 持有者不可用判断不看栅栏是否过期                   M24 轮转不记录选出的服务器 IP
#  M25 过期判断忽略轮转                                   M26 下一个实例拿到不可变的单例列表（#2680）
#  M27 轮转读方只看服务器 IP（master 的做法）            M28 轮转写完 IP 不复查栅栏
#  M29 分片不删下一实例 IP                                M30 分片在改写栅栏之前删下一实例 IP
#  M31 不拿回分片项（单测与端到端）                       M32..M37 拿回时逐个去掉保护条件（待分片/实例节点/遗留/待领取/失效转移节点/运行中）
#  M38 多分片门面不拿回                                   M39 单分片门面不拿回
#  M40 不接管旧版本的轮转                                 M41..M44 接管时逐个去掉条件（标记/待分片/IP 复读/运行中）
#  M45 兜底通过后不重读栅栏                               M46..M47 标记缺失时不看 processing 节点 / 不重读标记
#  M48 记录不按两个 IP 拆分                               M49 不重读下一实例 IP
#  M50 不回读就记单值                                     M51..M53 不让给 IP 指向的服务器 / 让出时不看标记 / 不看有无实例
#  M54 没有作业标签也接管                                 M55 越界分片项标记取令牌（NPE）
#  M56 ZooKeeper 分两步替换临时节点                       M57 兜底又认 failover 节点
#  M58 清空实例节点时不写 processing                     M59 有待分片就不算遗留（旧做法）
#  M60 持有者不可用也接管                                 M61 下一个 IP 是本机时持有者仍让出
#  M62..M63 分片/清空时删失效转移标记（旧做法）           M64 重置时删 failover 节点（旧做法）
#  M65 失效转移中的分片项也换栅栏                         M66 清空时保留失效转移中的栅栏
#  M67 认领正在运行的分片项                               M68 认领后栅栏被换就丢弃
#  M69 归还时先删节点后建标记
#  M70 失效转移关闭时仍保留转移中分片项的栅栏           M71 失效转移关闭时残留节点仍挡住拿回
#  M72 分片撞上认领就整轮放弃（旧做法）                 M73 会话过期后被 fence 的失效转移不归还
#  M74 归还时不看失效转移节点是否属于别人               M75 归还时不看失效转移是否开启
#  M76 重分片删掉失效转移标记（端到端）
#  只跑一部分：ONLY="M16 M62"，结果写到 fence-token-mutations-subset.txt
# 结果写到 scratch/probe-cov/fence-token-mutations.txt，最后一行是 DONE。
R=${CI_R}
P=$R/wt/probe-cov; O=$R/scratch/probe-cov; B=$R/triage-2026-12/bin
K=kernel/src/main/java/org/apache/shardingsphere/elasticjob/kernel
: "${HEAD_SHA:?HEAD_SHA is required}"
mkdir -p $O
OUT=$O/fence-token-mutations${ONLY:+-subset}.txt
selected() { [ -z "${ONLY:-}" ] || [[ " $ONLY " == *" ${1%%-*} "* ]]; }
if [ ! -d $P ]; then git -C $R/wt/fix-1549 worktree add --detach $P $HEAD_SHA > /dev/null 2>&1; fi
rm -f $OUT
echo "head $HEAD_SHA" >> $OUT
apply() {  # $1 file, $2 old, $3 new
  python3 -I - "$P/$1" "$2" "$3" <<'PY'
import sys
p, old, new = sys.argv[1:4]
s = open(p, encoding="utf-8").read()
assert s.count(old) == 1, (old, s.count(old))
open(p, "w", encoding="utf-8").write(s.replace(old, new))
PY
}
record() {  # $1 name, $2 log, $3 test class
  echo "$1 / $3: $(grep -a -E "Tests run:.*$3" $2 | tail -1 | sed 's/.*Tests run/Tests run/' | cut -c1-90) | $(grep -a -c 'COMPILATION ERROR' $2) compilation errors" >> $OUT
  grep -a -E "^\[ERROR\] +$3\.[A-Za-z0-9_]+" $2 | sed 's/\[ERROR\] */   failing: /' | cut -c1-200 | sort -u >> $OUT
}
run_one() {  # $1 name, $2 file, $3 old, $4 new, $5 module, $6.. test classes
  local name=$1 file=$2 old=$3 new=$4 module=$5; shift 5
  selected "$name" || return
  git -C $P checkout -q -f --detach $HEAD_SHA
  apply "$file" "$old" "$new" || { echo "$name: mutation did not apply" >> $OUT; return; }
  for t in "$@"; do
    (cd $P && $B/mvn-locked.sh $O/fence-token-$name-$t.log -pl $module -am test -Dtest=$t -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=true -Dspotless.check.skip=true -Dcheckstyle.skip=true -Drat.skip=true > /dev/null 2>&1)
    record "$name" $O/fence-token-$name-$t.log $t
  done
}
run_one M1-job-level-token $K/internal/sharding/ExecutionContextService.java \
  "            result.put(each, ItemFence.read(jobNodeStorage, each).getFencingToken());" \
  "            String jobToken = jobNodeStorage.getJobNodeDataDirectly(ShardingNode.FENCING_TOKEN);
            result.put(each, null == jobToken || jobToken.isEmpty() ? 0L : Long.parseLong(jobToken));" kernel ExecutionContextServiceTest
run_one M1-job-level-token-e2e $K/internal/sharding/ExecutionContextService.java \
  "            result.put(each, ItemFence.read(jobNodeStorage, each).getFencingToken());" \
  "            String jobToken = jobNodeStorage.getJobNodeDataDirectly(ShardingNode.FENCING_TOKEN);
            result.put(each, null == jobToken || jobToken.isEmpty() ? 0L : Long.parseLong(jobToken));" test/e2e FencingTokenE2ETest
run_one M2-misfire-not-reread $K/executor/ElasticJobExecutor.java \
  "                misfiredContexts.setFencingTokens(jobFacade.getFencingTokens(misfiredContexts.getShardingItemParameters().keySet()));" \
  "" kernel ElasticJobExecutorRoundCompletionTest
run_one M3-retain-drops-tokens $K/executor/facade/AbstractJobFacade.java \
  "        result.setFencingTokens(readyFencingTokens);" \
  "" kernel ShardingJobFacadeTest
run_one M4-execution-token-not-of-item $K/executor/ElasticJobExecutor.java \
  "        result.setFencingToken(shardingContexts.getFencingToken(item));" \
  "        result.setFencingToken(0L);" kernel ElasticJobExecutorFencingTest
run_multi() {  # $1 name, $2 module, $3.. test classes; the edits are in EDITS as triples: file, old, new
  local name=$1 module=$2; shift 2
  selected "$name" || return
  git -C $P checkout -q -f --detach $HEAD_SHA
  local i
  for ((i = 0; i < ${#EDITS[@]}; i += 3)); do
    apply "${EDITS[i]}" "${EDITS[i+1]}" "${EDITS[i+2]}" || { echo "$name: mutation did not apply" >> $OUT; return; }
  done
  for t in "$@"; do
    (cd $P && $B/mvn-locked.sh $O/fence-token-$name-$t.log -pl $module -am test -Dtest=$t -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=true -Dspotless.check.skip=true -Dcheckstyle.skip=true -Drat.skip=true > /dev/null 2>&1)
    record "$name" $O/fence-token-$name-$t.log $t
  done
}
S=$K/internal/sharding
SS=$S/ShardingService.java
FO=$K/internal/failover/FailoverService.java
AF=$K/executor/facade/AbstractJobFacade.java
SF=$K/executor/facade/SingleShardingJobFacade.java
MF=$K/executor/facade/ShardingJobFacade.java
one() {  # $1 name, $2 file, $3 old, $4 new, $5.. kernel test classes
  local name=$1 file=$2 old=$3 new=$4; shift 4
  EDITS=("$file" "$old" "$new")
  run_multi "$name" kernel "$@"
}
EDITS=("$SS"
  "        Map<Integer, String> assignedJobInstanceIds = getAssignedJobInstanceIds(shardingResults);"
  "        final long earlyToken = increaseFencingToken();
        Map<Integer, String> assignedJobInstanceIds = getAssignedJobInstanceIds(shardingResults);"
  "$SS"
  "        long fencingToken = increaseFencingToken();
        Map<Integer, String> result = new TreeMap<>();"
  "        long fencingToken = earlyToken;
        Map<Integer, String> result = new TreeMap<>();")
run_multi M5-token-before-fence-read kernel ShardingServiceTest
one M6-fence-written-blind "$SS" \
  "            if (jobNodeStorage.compareAndSetJobNode(ShardingNode.getFenceNode(entry.getKey()), currentFences.get(entry.getKey()), fence, false)) {" \
  "            jobNodeStorage.replaceJobNode(ShardingNode.getFenceNode(entry.getKey()), fence);
            if (!currentFences.isEmpty()) {" ShardingServiceTest
one M7-sharding-goes-on-after-failed-fence "$SS" \
  "It is sharded again at its next fire.\", jobName, entry.getKey());
                return null;" \
  "It is sharded again at its next fire.\", jobName, entry.getKey());" ShardingServiceTest
one M8-fence-not-read-again "$S/ItemFence.java" \
  "        value = jobNodeStorage.getJobNodeDataDirectly(ShardingNode.getFenceNode(item));
        return Strings.isNullOrEmpty(value) ? new ItemFence(0L, jobInstanceId) : parse(value);" \
  "        return new ItemFence(0L, jobInstanceId);" ItemFenceTest
one M9-claim-token-before-fence-read "$FO" \
  "            String current = jobNodeStorage.getJobNodeDataDirectly(fenceNode);
            if (!jobNodeStorage.isJobNodeExisted(FailoverNode.getItemsNode(item))) {
                return null;
            }
            String result = ItemFence.format(shardingService.increaseFencingToken(), jobInstanceId);" \
  "            long earlyToken = shardingService.increaseFencingToken();
            String current = jobNodeStorage.getJobNodeDataDirectly(fenceNode);
            if (!jobNodeStorage.isJobNodeExisted(FailoverNode.getItemsNode(item))) {
                return null;
            }
            String result = ItemFence.format(earlyToken, jobInstanceId);" FailoverServiceTest
one M10-result-not-read-back "$SS" \
  "        return isOverwritten(fences) ? \"the fences or the instance nodes of its sharding items have been written by another sharding, by a failover or by the rotation, or cannot be read\" : null;" \
  "        return null;" ShardingServiceTest
one M11-flag-not-set-after-failed-fence "$SS" \
  "        if (null == result) {
            setReshardingFlagDirectly();
            return null;" \
  "        if (null == result) {
            return null;" ShardingServiceTest
one M12-flag-not-set-after-failed-transaction "$SS" \
  "jobName);
            setReshardingFlagDirectly();
            return null;" \
  "jobName);
            return null;" ShardingServiceTest
one M13-instance-nodes-not-read-back "$SS" \
  "            if (!ItemFence.parse(entry.getValue()).getJobInstanceId().equals(jobInstanceId)) {" \
  "            if (!jobInstanceId.equals(jobInstanceId)) {" ShardingServiceTest
one M14-claim-ignores-removed-flag "$FO" \
  "            if (!jobNodeStorage.isJobNodeExisted(FailoverNode.getItemsNode(item))) {
                return null;
            }
" "" FailoverServiceTest
one M15-claim-does-not-reread "$FO" \
  "            if (isFenceReplaced(crashedItem, fence)) {" \
  "            if (null == fence) {" FailoverServiceTest
one M16-rearm-only-while-fence-names-instance "$FO" \
  "        if (jobInstanceId.equals(getFailoverInstance(item))) {" \
  "        if (jobInstanceId.equals(getFailoverInstance(item)) && jobInstanceId.equals(shardingService.getItemFence(item).getJobInstanceId())) {" FailoverServiceTest
one M17-no-tombstone "$SS" \
  "                newJobInstanceIds.put(i, \"\");" "" ShardingServiceTest
one M18-resharding-removes-fences "$SS" \
  "            jobNodeStorage.removeJobNodeIfExisted(ShardingNode.getInstanceNode(i));
" \
  "            jobNodeStorage.removeJobNodeIfExisted(ShardingNode.getInstanceNode(i));
            jobNodeStorage.removeJobNodeIfExisted(ShardingNode.getFenceNode(i));
" ShardingServiceTest
one M19-flags-of-removed-items-kept "$SS" \
  "                jobNodeStorage.removeJobNodeIfExisted(FailoverNode.getItemsNode(i));
" "" ShardingServiceTest
one M20-no-marker "$SS" \
  "                result.add(TransactionOperation.opAdd(jobNodePath.getFullPath(ShardingNode.getFenceMarkerNode(shardingItem)), fencingToken));
" "" ShardingServiceTest
HELD="
                || shardingService.isAssignedWithoutFence(item, jobInstanceId, serverIp) && fence.getFencingToken() == shardingService.getItemFence(item).getFencingToken();"
one M21-owner-check-ignores-older-versions "$AF" "$HELD" ";" ShardingJobFacadeTest
EDITS=("$AF" "$HELD" ";")
run_multi M21-e2e test/e2e AssignmentWithoutFenceE2ETest
one M22-rotation-reader-trusts-stale-fence "$SF" \
  "        return holder.isEmpty() || shardingService.isFenceLeftBehind(0)" \
  "        return holder.isEmpty()" SingleShardingJobFacadeTest
one M23-unavailable-holder-ignores-stale-fence "$SF" \
  "
                && !shardingService.isFenceLeftBehind(0);" ";" SingleShardingJobFacadeTest
one M24-rotation-not-recorded "$SF" \
  "        jobNodeStorage.fillJobNode(ShardingNode.FENCED_NEXT_JOB_INSTANCE_IP, null == previousServerIp ? nextServerIp : previousServerIp + \",\" + nextServerIp);
" "" SingleShardingJobFacadeTest
one M25-left-behind-ignores-rotation "$SS" \
  "        return (null == recorded || !Splitter.on(',').splitToList(recorded).contains(nextServerIp))" \
  "        return false && (null == recorded)" ShardingServiceTest
one M26-singleton-list "$SF" \
  "? new ArrayList<>(Collections.singletonList(0))" \
  "? Collections.singletonList(0)" SingleShardingJobFacadeTest
one M27-rotation-reader-ignores-fence "$SF" \
  "                : holder.equals(jobInstance.getJobInstanceId());" \
  "                : nextJobInstanceServerIp.equals(jobInstance.getServerIp());" SingleShardingJobFacadeTest
one M28-rotation-does-not-recheck-fence "$SF" \
  "                    jobNodeStorage.removeJobNodeIfEquals(ShardingNode.NEXT_JOB_INSTANCE_IP, nextServerIp);
" "" SingleShardingJobFacadeTest
one M29-sharding-keeps-server-ip "$SS" \
  "        jobNodeStorage.removeJobNodeIfExisted(ShardingNode.NEXT_JOB_INSTANCE_IP);
" "" ShardingServiceTest
EDITS=("$SS"
  "        jobNodeStorage.removeJobNodeIfExisted(ShardingNode.NEXT_JOB_INSTANCE_IP);
"
  ""
  "$SS"
  "        Map<Integer, String> result = replaceFences(shardingTotalCount, shardingResults, failingOverItems);"
  "        jobNodeStorage.removeJobNodeIfExisted(ShardingNode.NEXT_JOB_INSTANCE_IP);
        Map<Integer, String> result = replaceFences(shardingTotalCount, shardingResults, failingOverItems);")
run_multi M30-server-ip-removed-before-fences kernel ShardingServiceTest
one M31-no-take-back "$SS" \
  "            String taken = replaceFence(each, fence, jobInstanceId);" \
  "            String taken = null;" ShardingServiceTest
EDITS=("$SS"
  "            String taken = replaceFence(each, fence, jobInstanceId);"
  "            String taken = null;")
run_multi M31-e2e test/e2e FailoverOwnerReturnsE2ETest
one M32-take-back-ignores-sharding-flag "$SS" \
  "        return !isNeedSharding() && jobInstanceId.equals(" \
  "        return jobInstanceId.equals(" ShardingServiceTest
one M33-take-back-ignores-instance-node "$SS" \
  "jobInstanceId.equals(jobNodeStorage.getJobNodeDataDirectly(ShardingNode.getInstanceNode(item))) && !isFenceLeftBehind(item)" \
  "!isFenceLeftBehind(item)" ShardingServiceTest
one M34-take-back-ignores-left-behind "$SS" \
  " && !isFenceLeftBehind(item)
" "
" ShardingServiceTest
one M35-take-back-ignores-failover-flag "$SS" \
  "(jobNodeStorage.isJobNodeExisted(FailoverNode.getItemsNode(item)) || " "(" ShardingServiceTest
one M36-take-back-ignores-failover-node "$SS" \
  " || jobNodeStorage.isJobNodeExisted(FailoverNode.getExecutionFailoverNode(item)));" ");" ShardingServiceTest
one M37-take-back-ignores-running-item "$SS" \
  "&& !executionService.hasRunningItems(Collections.singletonList(item));" ";" ShardingServiceTest
one M38-multi-facade-does-not-take-back "$MF" \
  "        takeBack(shardingItems, JobRegistry.getInstance().getJobInstance(jobConfig.getJobName()));
" "" ShardingJobFacadeTest
one M39-single-facade-does-not-take-back "$SF" \
  "                takeBack(shardingItems, JobRegistry.getInstance().getJobInstance(jobConfig.getJobName()));
" "" SingleShardingJobFacadeTest
one M40-older-rotation-not-taken-over "$SF" \
  "        takeOverIfRotationIsNotRecognized(jobInstance, nextServerIp);
" "" SingleShardingJobFacadeTest
one M41-take-over-ignores-marker "$SF" \
  "shardingToken.equals(String.valueOf(itemFence.getFencingToken())) && " "" SingleShardingJobFacadeTest
one M42-take-over-ignores-sharding-flag "$SF" \
  " || isNeedSharding()" "" SingleShardingJobFacadeTest
one M43-take-over-does-not-reread-server-ip "$SF" \
  " || !nextServerIp.equals(jobNodeStorage.getJobNodeDataDirectly(ShardingNode.NEXT_JOB_INSTANCE_IP))" "" SingleShardingJobFacadeTest
one M44-take-over-ignores-running-item "$SF" \
  "
                || executionService.hasRunningItems(Collections.singletonList(0))) {" ") {" SingleShardingJobFacadeTest
one M45-fallback-keeps-fence-which-is-replaced "$AF" \
  " && fence.getFencingToken() == shardingService.getItemFence(item).getFencingToken();" ";" ShardingJobFacadeTest
one M46-missing-marker-ignores-processing-node "$SS" \
  " && !jobNodeStorage.isJobNodeExisted(ShardingNode.PROCESSING)
                    && null == jobNodeStorage.getJobNodeDataDirectly(markerNode);" \
  " && null == jobNodeStorage.getJobNodeDataDirectly(markerNode);" ShardingServiceTest
one M47-missing-marker-not-read-again "$SS" \
  " && !jobNodeStorage.isJobNodeExisted(ShardingNode.PROCESSING)
                    && null == jobNodeStorage.getJobNodeDataDirectly(markerNode);" \
  " && !jobNodeStorage.isJobNodeExisted(ShardingNode.PROCESSING);" ShardingServiceTest
one M48-record-not-split "$SS" \
  "!Splitter.on(',').splitToList(recorded).contains(nextServerIp)" \
  "!recorded.equals(nextServerIp)" ShardingServiceTest
one M49-server-ip-not-read-again "$SS" \
  "
                && nextServerIp.equals(jobNodeStorage.getJobNodeDataDirectly(ShardingNode.NEXT_JOB_INSTANCE_IP));" ";" ShardingServiceTest
one M50-record-replaced-without-reading-server-ip "$SF" \
  "        if (nextServerIp.equals(jobNodeStorage.getJobNodeDataDirectly(ShardingNode.NEXT_JOB_INSTANCE_IP))) {" \
  "        if (null != nextServerIp) {" SingleShardingJobFacadeTest
one M51-item-not-left-to-next-server "$SF" \
  "return !isLeftToNextServer(jobInstance, nextServerIp, jobLabel) && " "return " SingleShardingJobFacadeTest
one M52-item-left-although-fence-is-newer "$SF" \
  "
                && String.valueOf(itemFence.getFencingToken()).equals(jobNodeStorage.getJobNodeDataDirectly(ShardingNode.getFenceMarkerNode(0)))" "" SingleShardingJobFacadeTest
one M53-item-left-to-server-without-instance "$SF" \
  "
                && getEligibleJobInstances(jobLabel).stream().anyMatch(each -> nextServerIp.equals(each.getServerIp()))" "" SingleShardingJobFacadeTest
one M54-take-over-without-label "$SF" \
  "jobInst.isEligibleFor(jobConfig.getLabel()) && isSelectedByRotation(jobInst, nextJobInstIP, jobConfig.getLabel())" \
  "isSelectedByRotation(jobInst, nextJobInstIP, jobConfig.getLabel()) && jobInst.isEligibleFor(jobConfig.getLabel())" SingleShardingJobFacadeTest
one M55-marker-of-item-without-fence "$SS" \
  "null == fence ? \"\" : String.valueOf(ItemFence.parse(fence).getFencingToken());" \
  "String.valueOf(ItemFence.parse(fence).getFencingToken());" ShardingServiceTest
EDITS=(registry-center/provider/zookeeper-curator/src/main/java/org/apache/shardingsphere/elasticjob/reg/zookeeper/ZookeeperRegistryCenter.java
  "            return replaceEphemeralNode(key, data);"
  "            removeNode(key);
            return createNode(key, data, CreateMode.EPHEMERAL);")
run_multi M56-ephemeral-node-replaced-in-two-calls registry-center/provider/zookeeper-curator ZookeeperRegistryCenterPersistRaceTest
one M57-failover-node-counts-without-fence "$SS" \
  "        return isFenceLeftBehind(item) && (jobInstanceId.equals(jobNodeStorage.getJobNodeDataDirectly(ShardingNode.getInstanceNode(item)))" \
  "        return isFenceLeftBehind(item) && (jobInstanceId.equals(jobNodeStorage.getJobNodeDataDirectly(ShardingNode.getInstanceNode(item)))
                || jobInstanceId.equals(jobNodeStorage.getJobNodeDataDirectly(FailoverNode.getExecutionFailoverNode(item)))" ShardingServiceTest
one M58-clearing-without-processing-node "$SS" \
  "                    processingToRemove = true;
                    jobNodeStorage.fillEphemeralJobNode(ShardingNode.PROCESSING, \"\");
                    clearShardingInfoWithoutEligibleJobInstance(jobConfig);" \
  "                    clearShardingInfoWithoutEligibleJobInstance(jobConfig);" ShardingServiceTest
one M59-pending-resharding-hides-missing-marker "$SS" \
  " && !jobNodeStorage.isJobNodeExisted(ShardingNode.PROCESSING)
                    && null ==" \
  " && !isNeedSharding()
                    && null ==" ShardingServiceTest
one M60-take-over-from-unavailable-holder "$SF" \
  "each.getJobInstanceId().equals(itemFence.getJobInstanceId()) && " "" SingleShardingJobFacadeTest
one M61-holder-leaves-item-to-its-own-server "$SF" \
  "        if (nextServerIp.equals(jobInstance.getServerIp()) || StringUtils.isBlank(fenceAtRunStart)) {" \
  "        if (StringUtils.isBlank(fenceAtRunStart)) {" SingleShardingJobFacadeTest
FLAGS_LOOP="        for (int i = 0; i < shardingTotalCount; i++) {
            jobNodeStorage.removeJobNodeIfExisted(FailoverNode.getItemsNode(i));
        }
"
BEFORE_STRATEGY="        JobShardingStrategy jobShardingStrategy = TypedSPILoader.getService("
one M62-sharding-removes-failover-flags "$SS" "$BEFORE_STRATEGY" "$FLAGS_LOOP$BEFORE_STRATEGY" ShardingServiceTest
CLEARING="        replaceFences(shardingTotalCount, Collections.emptyMap(), Collections.emptySet());"
one M63-clearing-removes-failover-flags "$SS" "$CLEARING" "$FLAGS_LOOP$CLEARING" ShardingServiceTest
EDITS=("$SS" "$CLEARING" "$FLAGS_LOOP$CLEARING")
run_multi M63-e2e test/e2e JobLabelFailoverE2ETest
NODES_LINE="            jobNodeStorage.createJobNodeIfNeeded(ShardingNode.ROOT + \"/\" + i);"
NODES_REMOVED="            jobNodeStorage.removeJobNodeIfExisted(FailoverNode.getExecutionFailoverNode(i));
            jobNodeStorage.removeJobNodeIfExisted(FailoverNode.getExecutingFailoverNode(i));
"
one M64-reset-removes-failover-nodes "$SS" "$NODES_LINE" "$NODES_REMOVED$NODES_LINE" ShardingServiceTest
EDITS=("$SS" "$NODES_LINE" "$NODES_REMOVED$NODES_LINE")
run_multi M64-e2e test/e2e FailoverAfterReshardE2ETest
one M65-fence-of-failing-over-item-replaced "$SS" \
  "replaceFences(shardingTotalCount, shardingResults, failingOverItems);" \
  "replaceFences(shardingTotalCount, shardingResults, Collections.emptySet());" ShardingServiceTest
one M66-clearing-keeps-failing-over-fences "$SS" "$CLEARING" \
  "        replaceFences(shardingTotalCount, Collections.emptyMap(), getFailingOverItems(shardingTotalCount));" ShardingServiceTest
one M67-claim-takes-running-item "$FO" \
  ".filter(each -> !jobNodeStorage.isJobNodeExisted(ShardingNode.getRunningNode(each))).findFirst();" \
  ".findFirst();" FailoverServiceTest
one M68-claim-drops-replaced-failover "$FO" \
  "                handBackFailover(crashedItem, jobInstanceId);" \
  "                removeFailoverNodesOwnedBy(crashedItem, jobInstanceId);" FailoverServiceTest
one M69-hand-back-removes-nodes-before-flag "$FO" \
  "        jobNodeStorage.createJobNodeIfNeeded(FailoverNode.getItemsNode(item));
        removeFailoverNodesOwnedBy(item, jobInstanceId);" \
  "        removeFailoverNodesOwnedBy(item, jobInstanceId);
        jobNodeStorage.createJobNodeIfNeeded(FailoverNode.getItemsNode(item));" FailoverServiceTest
one M70-fences-kept-with-failover-disabled "$SS" \
  "jobConfig.isFailover() ? getFailingOverItems(shardingTotalCount) : Collections.emptySet();" \
  "getFailingOverItems(shardingTotalCount);" ShardingServiceFailoverTest
one M71-left-over-nodes-block-take-back "$SS" \
  "        return configService.load(true).isFailover()
                && (" \
  "        return (" ShardingServiceFailoverTest
one M72-sharding-gives-up-on-claimed-fence "$SS" \
  "            } else if (!isClaimedByFailover(entry.getKey())) {" \
  "            } else {" ShardingServiceFailoverTest
one M73-expired-failover-node-not-handed-back "$FO" \
  "        jobNodeStorage.executeInLeader(FailoverNode.LATCH, () -> {
            if (jobInstanceId.equals(jobNodeStorage.getJobNodeDataDirectly(FailoverNode.getExecutingFailoverNode(item))) && null == getFailoverInstance(item)
                    && isFailoverEnabled()) {
                handBackFailover(item, jobInstanceId);
            }
        });" \
  "" FailoverServiceTest
one M74-hand-back-past-failover-node-of-other "$FO" \
  " && null == getFailoverInstance(item)" "" FailoverServiceTest
one M75-hand-back-with-failover-disabled "$FO" \
  "
                    && isFailoverEnabled()" "" FailoverServiceTest
EDITS=("$SS" "$BEFORE_STRATEGY" "$FLAGS_LOOP$BEFORE_STRATEGY")
run_multi M76-e2e test/e2e FailoverAfterReshardE2ETest
git -C $P checkout -q -f --detach $HEAD_SHA
echo DONE >> $OUT
