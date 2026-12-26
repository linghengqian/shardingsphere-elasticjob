#!/usr/bin/env bash
# Usage: mutate.sh <name>. Breaks the product in a way which the fixed test must notice.
set -euo pipefail
cd "$(dirname "$0")/.."
case "$1" in
reshard)
  # The product code as it was before b69460c0f, which made a resharding keep the failover of a crashed execution.
  git diff b69460c0f~1 b69460c0f -- 'kernel/src/main' | git apply -R
  ;;
rearm)
  # A job instance which comes online no longer takes over a failover which was left behind.
  python3 - <<'EOF'
path = 'kernel/src/main/java/org/apache/shardingsphere/elasticjob/kernel/internal/failover/FailoverListenerManager.java'
source = open(path, encoding='utf-8').read()
old = 'for (Entry<Integer, JobInstance> entry : allFailoveringItems.entrySet()) {\n                if (isCrashed('
assert source.count(old) == 1
open(path, 'w', encoding='utf-8').write(source.replace(old, old.replace('if (isCrashed(', 'if (false && isCrashed(')))
EOF
  ;;
*)
  echo "unknown mutation $1"
  exit 1
  ;;
esac
git diff --stat
