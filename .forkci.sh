rm -f .forkci.sh
A='--batch-mode --no-transfer-progress -Dmaven.javadoc.skip=true'
T='-Dtest=org.apache.shardingsphere.elasticjob.spring.**.*Test -Dsurefire.failIfNoSpecifiedTests=false -DfailIfNoTests=false'
step() { n=$1; shift; "$@" > "$n.log" 2>&1; r=$?; echo "STEP $n=$r"; [ $r = 0 ] || grep -E "Tests run:.*(Fail|Err)[a-z]*: [1-9]|<<< (FAIL|ERR)|ERROR\]|BUILD FAIL|Failed to execute|WARNING.*\.java" "$n.log" | head -30; }
# The branch merged with the current master.
git checkout -q -- . 
git fetch -q --unshallow origin
git fetch -q https://github.com/apache/shardingsphere-elasticjob.git master
echo "master=$(git rev-parse FETCH_HEAD)"
git -c user.name=ci -c user.email=ci@localhost merge -q --no-edit FETCH_HEAD && echo MERGED || { echo MERGE-FAILED; exit 1; }
step spotless ./mvnw $A spotless:check -Pcheck
step checkstyle ./mvnw $A checkstyle:check -Pcheck
step build ./mvnw $A clean install -Pcheck -T1C
if [ "$RUNNER_OS" = Linux ]; then
    step sb3 ./mvnw $A -Pspring-boot-3 -Dmaven.main.skip=true -pl spring/boot-starter,spring/namespace -am test $T -T1C
    step sb4 ./mvnw $A -Pspring-boot-4 -Dmaven.main.skip=true -pl spring/boot-starter,spring/namespace -am test $T -T1C
    step sb3full ./mvnw $A -Pspring-boot-3 -pl spring/boot-starter,spring/namespace -am clean test $T -T1C
    step sb4full ./mvnw $A -Pspring-boot-4 -pl spring/boot-starter,spring/namespace -am clean test $T -T1C
fi
step examples ./mvnw clean package -B -f examples/pom.xml -T1C
step install ./mvnw $A clean install -DskipTests -T1C
for i in $(seq 10); do step kernel$i ./mvnw $A -pl kernel test '-Dtest=JobSchedulerTest,JobTracingEventBusTest' -Dsurefire.failIfNoSpecifiedTests=false; done
for i in $(seq 5); do step spring$i ./mvnw $A -pl spring/core,spring/boot-starter,spring/namespace test '-Dtest=JobBootstrapShutdown*Test,JobBeanDefinitionParserTest' -Dsurefire.failIfNoSpecifiedTests=false; done
grep -hE "Tests run: [0-9]+, Fail" kernel1.log spring1.log | grep -v " in " 
