rm -f .forkci.sh .github/workflows/fork-run.yml
ok=0
for i in $(seq 15); do
  ./mvnw -B -ntp test -pl kernel -am '-Dtest=SnapshotService*Test,SensitiveInfoUtilsTest' -Dsurefire.failIfNoSpecifiedTests=false > os.log 2>&1 || ok=1
  echo "ROUND $i"; grep -E "Tests run: |BUILD|^\[ERROR\]   |COMPILATION" os.log | cut -c1-250
done
exit $ok
