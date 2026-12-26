#!/usr/bin/env bash
# The CI version of the local Maven wrapper: one job runs one Maven at a time anyway.
LOG="$1"; shift
mkdir -p "$(dirname "$LOG")"
./mvnw -B -ntp "$@" > "$LOG" 2>&1
code=$?
echo "mvn exit code: $code" >> "$LOG"
exit $code
