#!/bin/bash
# 用法: HEAD_SHA=<提交> mutate-review-fix.sh
# 在 wt/probe-cov 上依次施加五个变异（多个分片项且无超时的路径里的日志、该处接住 Error 的分支、有超时路径里的日志、注册 running 节点失败时的记录、该处对 Error 的处理），
# 每个变异跑一次 ElasticJobExecutorRunningNodeTest，记录失败的用例，然后还原。结果在 scratch/probe-cov/review-fix-mutations.txt，最后一行 DONE。
R=${CI_R}
P=$R/wt/probe-cov; O=$R/scratch/probe-cov; B=$R/triage-2026-12/bin
F=kernel/src/main/java/org/apache/shardingsphere/elasticjob/kernel/executor/ElasticJobExecutor.java
rm -f $O/review-fix-mutations.txt
echo "head $HEAD_SHA" >> $O/review-fix-mutations.txt
run_one() {  # $1 name, $2 old, $3 new
  git -C $P checkout -q -f --detach $HEAD_SHA
  python3 -I - "$P/$F" "$2" "$3" <<'PY' || { echo "$1: mutation did not apply" >> $O/review-fix-mutations.txt; return; }
import sys
p, old, new = sys.argv[1:4]
s = open(p, encoding="utf-8").read()
assert s.count(old) == 1, (old, s.count(old))
open(p, "w", encoding="utf-8").write(s.replace(old, new))
PY
  (cd $P && $B/mvn-locked.sh $O/review-fix-$1.log -pl kernel -am test -Dtest=ElasticJobExecutorRunningNodeTest -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=true -Dspotless.check.skip=true -Dcheckstyle.skip=true -Drat.skip=true > /dev/null 2>&1)
  echo "$1: $(grep -a -E 'Tests run:.*ElasticJobExecutorRunningNodeTest' $O/review-fix-$1.log | tail -1 | sed 's/.*Tests run/Tests run/' | cut -c1-90) | $(grep -a -c 'COMPILATION ERROR' $O/review-fix-$1.log) compilation errors" >> $O/review-fix-mutations.txt
  grep -a -E "^\[ERROR\] +ElasticJobExecutorRunningNodeTest\.[A-Za-z0-9_]+" $O/review-fix-$1.log | sed 's/\[ERROR\] */   failing: /' | cut -c1-200 | sort -u >> $O/review-fix-mutations.txt
}
run_one failure-not-logged 'log.warn("Job '"'"'{}'"'"' sharding item {} threw an exception, ignore it.", jobConfig.getJobName(), each.getItem(), ex);' '// the failure is not logged'
run_one failure-not-recorded '            itemErrorMessages.putIfAbsent(execution.getItem(), ExceptionUtils.transform(ex));
            throw ex;' '            throw ex;'
run_one error-branch-removed '} catch (final RuntimeException | Error ex) {
                    // CHECKSTYLE:ON
                    // The future of the task is not read' '} catch (final RuntimeException ex) {
                    // CHECKSTYLE:ON
                    // The future of the task is not read'
run_one timeout-failure-not-logged '        thrown.forEach((item, cause) -> log.warn("Job '"'"'{}'"'"' sharding item {} threw an exception, ignore it.", jobConfig.getJobName(), item, cause));' '        thrown.forEach((item, cause) -> { });'
run_one register-catch-without-error 'jobFacade.registerRunningNode(execution.getItem(), execution.getJobInstanceId());
            // CHECKSTYLE:OFF
        } catch (final RuntimeException | Error ex) {' 'jobFacade.registerRunningNode(execution.getItem(), execution.getJobInstanceId());
            // CHECKSTYLE:OFF
        } catch (final RuntimeException ex) {'
git -C $P checkout -q -f --detach $HEAD_SHA
echo DONE >> $O/review-fix-mutations.txt
