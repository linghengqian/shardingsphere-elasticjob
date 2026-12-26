package org.apache.shardingsphere.elasticjob.test.e2e.raw.sharding;

import org.apache.shardingsphere.elasticjob.test.e2e.raw.ChaosRegistryCenter;
import org.junit.jupiter.api.RepeatedTest;

class LongFencingTokenChaosE2ETest extends FencingTokenE2ETest {
    
    private static int failures;

    @Override
    @RepeatedTest(100000)
    void assertFencingTokenIncreasesWhenShardingItemsAreAssignedAgain() {
        ChaosRegistryCenter.clear();
        try {
            super.assertFencingTokenIncreasesWhenShardingItemsAreAssignedAgain();
        } catch (final Throwable ex) {
            if (failures++ < 3) {
                System.out.println("TRACE of failure in FencingTokenE2ETest#assertFencingTokenIncreasesWhenShardingItemsAreAssignedAgain: " + ex);
                ex.printStackTrace(System.out);
                ChaosRegistryCenter.trace().forEach(System.out::println);
            }
            throw ex;
        }
    }
    
    @Override
    void assertExecutionDoesNotCarryTokenWhichIsNotAssignedYet() {
    }
}
