rm -f .forkci.sh .github/workflows/fork-run.yml
./mvnw -B -ntp -Pcheck validate spotless:check > check.log 2>&1; echo CHECK=$?; grep -E "ERROR|WARN.*java:\[" check.log | head -30
./mvnw -B -ntp install > full.log 2>&1; echo BUILD=$?; grep -E "Tests run: [0-9]{3,}, F|Tests run:.*ContextClose|FAILURE|BUILD|Tests run:.*Fail[a-z]*: [1-9]" full.log | cut -c1-250 | head -30
