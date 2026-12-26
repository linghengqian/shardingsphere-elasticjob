#!/usr/bin/env bash
# Usage: mutate.sh <name>. Breaks the product in a way which the end-to-end test of the resharding must notice.
set -euo pipefail
cd "$(dirname "$0")/.."
python3 -I - "$1" <<'EOF'
import sys

name = sys.argv[1]
kernel = 'kernel/src/main/java/org/apache/shardingsphere/elasticjob/kernel/internal/'


def edit(path, old, new):
    with open(kernel + path, encoding='utf-8') as file:
        source = file.read()
    assert source.count(old) == 1, (name, old)
    with open(kernel + path, 'w', encoding='utf-8') as file:
        file.write(source.replace(old, new))


# The point at which the sharding writes its result, where a removal of failover state goes.
before = '        resetShardingInfo(shardingTotalCount);\n        if (!jobNodeStorage.executeInTransactionStrict('
with_removal = '        resetShardingInfo(shardingTotalCount);\n        for (int i = 0; i < shardingTotalCount; i++) {\n%s        }\n        if (!jobNodeStorage.executeInTransactionStrict('
remove = '            jobNodeStorage.removeJobNodeIfExisted(FailoverNode.%s(i));\n'
if 'reshard-nodes' == name:
    edit('sharding/ShardingService.java', before, with_removal % (remove % 'getExecutionFailoverNode' + remove % 'getExecutingFailoverNode'))
elif 'reshard-flags' == name:
    edit('sharding/ShardingService.java', before, with_removal % (remove % 'getItemsNode'))
elif 'rearm' == name:
    # A job instance which comes online no longer takes over a failover which was left behind.
    old = 'for (Entry<Integer, JobInstance> entry : allFailoveringItems.entrySet()) {\n                if (isCrashed('
    edit('failover/FailoverListenerManager.java', old, old.replace('if (isCrashed(', 'if (false && isCrashed('))
else:
    sys.exit('unknown mutation ' + name)
EOF
git diff --stat
