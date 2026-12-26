package org.apache.shardingsphere.elasticjob.test.e2e.raw.timeout;

import org.apache.shardingsphere.elasticjob.test.e2e.raw.ChaosRegistryCenter;
import org.junit.jupiter.api.RepeatedTest;

class OldScheduleKeptShardingItemChaosE2ETest extends OldScheduleKeptShardingItemE2ETest {
    
    private static int failures;

    @Override
    @RepeatedTest(100000)
    void assertTimedOutShardingItemIsNotRunAgainWhileItsThreadRuns() {
        ChaosRegistryCenter.clear();
        try {
            super.assertTimedOutShardingItemIsNotRunAgainWhileItsThreadRuns();
        } catch (final Throwable ex) {
            if (failures++ < 3) {
                System.out.println("TRACE of failure in OldScheduleKeptShardingItemE2ETest#assertTimedOutShardingItemIsNotRunAgainWhileItsThreadRuns: " + ex);
                ex.printStackTrace(System.out);
                ChaosRegistryCenter.trace().forEach(System.out::println);
            }
            throw ex;
        }
    }
}
