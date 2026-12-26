package org.apache.shardingsphere.elasticjob.test.e2e.raw.lastfire;

import org.apache.shardingsphere.elasticjob.test.e2e.raw.ChaosRegistryCenter;
import org.junit.jupiter.api.RepeatedTest;

class LongShutdownAfterLastFireMissedWhileRunningChaosE2ETest extends ShutdownAfterLastFireMissedWhileRunningE2ETest {
    
    private static int failures;

    @Override
    @RepeatedTest(100000)
    void assertDoNotInterruptRunningExecutionWhenLastFireIsMissed() throws InterruptedException {
        ChaosRegistryCenter.clear();
        try {
            super.assertDoNotInterruptRunningExecutionWhenLastFireIsMissed();
        } catch (final Throwable ex) {
            if (failures++ < 3) {
                System.out.println("TRACE of failure in ShutdownAfterLastFireMissedWhileRunningE2ETest#assertDoNotInterruptRunningExecutionWhenLastFireIsMissed: " + ex);
                ex.printStackTrace(System.out);
                ChaosRegistryCenter.trace().forEach(System.out::println);
            }
            throw ex;
        }
    }
}
