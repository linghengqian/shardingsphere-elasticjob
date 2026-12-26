#!/usr/bin/env bash
# Usage: run.sh <expectation: pass|fail> <JVMs> <minutes> <spike> <slow> <rounds> <test class>...
# Runs the test classes in each JVM, <rounds> times over, with the delays of the injection profile, for at most <minutes>.
# "pass" fails the job if any repetition fails. "fail" is for the controls, which must fail: the job fails if nothing fails.
set -uo pipefail
expectation=$1; jvms=$2; minutes=$3; spike=$4; slow=$5; rounds=$6; shift 6
cd "$(dirname "$0")/.." || exit 1
./mvnw -B -ntp -q -pl test/e2e dependency:build-classpath -Dmdep.outputFile="$PWD/cp.txt" || exit 1
CP=$(cat cp.txt)
version=$(tr ':' '\n' < cp.txt | sed -n 's|.*/junit-platform-engine-\(.*\)\.jar$|\1|p' | head -1)
./mvnw -B -ntp -q dependency:get -Dartifact="org.junit.platform:junit-platform-launcher:$version" || exit 1
LAUNCHER=$HOME/.m2/repository/org/junit/platform/junit-platform-launcher/$version/junit-platform-launcher-$version.jar
rm -rf ci-chaos/out ci-chaos/logs
mkdir -p ci-chaos/out ci-chaos/logs
# shellcheck disable=SC2046
javac -proc:none -d ci-chaos/out -cp "test/e2e/target/test-classes:$CP:$LAUNCHER" $(find ci-chaos/src -name '*.java') || exit 1
pids=()
for i in $(seq "$jvms"); do
  (
    for round in $(seq "$rounds"); do
      echo "== round $round"
      java -Xmx700m -Dprogress=20 -Dchaos.spike="$spike" -Dchaos.slow="$slow" -Dlogback.statusListenerClass=ch.qos.logback.core.status.NopStatusListener \
        -cp "ci-chaos/out:test/e2e/target/test-classes:$CP:$LAUNCHER" RunRepeat "$@"
    done
  ) > "ci-chaos/logs/jvm-$i.log" 2>&1 &
  pids+=($!)
done
end=$(($(date +%s) + minutes * 60))
while [ "$(date +%s)" -lt "$end" ]; do
  alive=0
  for p in "${pids[@]}"; do kill -0 "$p" 2>/dev/null && alive=$((alive + 1)); done
  [ "$alive" -eq 0 ] && break
  # A control has shown what it is for as soon as each JVM has failed a few times.
  if [ "$expectation" = fail ] && [ "$(cat ci-chaos/logs/jvm-*.log | grep -a -c '^FAILED')" -ge 6 ]; then break; fi
  sleep 10
done
for p in "${pids[@]}"; do pkill -9 -P "$p" 2>/dev/null; kill -9 "$p" 2>/dev/null; done
repetitions=0
failures=0
for log in ci-chaos/logs/jvm-*.log; do
  last=$(grep -a '^progress' "$log" | tail -1)
  failed=$(grep -a -c '^FAILED' "$log")
  summaries=$(grep -a -E '\[ +[0-9]+ tests (successful|failed) +\]' "$log" | tr -s ' ' | tr '\n' ' ')
  echo "$log: $last | FAILED lines: $failed | $summaries"
  succeeded=$(grep -a -E '\[ +[0-9]+ tests successful +\]' "$log" | awk '{s += $2} END {print s + 0}')
  [ "$succeeded" -eq 0 ] && succeeded=$(echo "$last" | awk '{print $2 + 0}')
  repetitions=$((repetitions + succeeded))
  failures=$((failures + failed))
done
echo "RESULT expectation=$expectation repetitions>=$repetitions failures=$failures"
echo "---- failures by message"
grep -a -h '^FAILED' ci-chaos/logs/jvm-*.log | sed 's/^FAILED #[0-9]* [^:]*: //; s/0x[0-9a-f]*/X/g; s/[0-9]\{6,\}/N/g' | cut -c1-200 | sort | uniq -c | sort -rn | head -10
echo "---- first trace"
awk '/^TRACE of failure/ {found++} found == 1 {print; lines++} lines > 160 {exit}' ci-chaos/logs/jvm-*.log | cut -c1-220
if [ "$repetitions" -eq 0 ] && [ "$failures" -eq 0 ]; then echo "nothing ran"; exit 1; fi
if [ "$expectation" = pass ]; then [ "$failures" -eq 0 ]; else [ "$failures" -gt 0 ]; fi
