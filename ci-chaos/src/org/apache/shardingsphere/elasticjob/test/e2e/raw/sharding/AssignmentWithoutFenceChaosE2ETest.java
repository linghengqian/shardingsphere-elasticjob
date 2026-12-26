package org.apache.shardingsphere.elasticjob.test.e2e.raw.sharding;

import org.apache.shardingsphere.elasticjob.test.e2e.raw.ChaosRegistryCenter;
import org.junit.jupiter.api.RepeatedTest;

class AssignmentWithoutFenceChaosE2ETest extends AssignmentWithoutFenceE2ETest {
    
    private static int failures;

    @Override
    @RepeatedTest(40)
    void assertShardingItemRunsAfterVersionWithoutFencesHasAssignedIt() {
        ChaosRegistryCenter.clear();
        try {
            super.assertShardingItemRunsAfterVersionWithoutFencesHasAssignedIt();
        } catch (final Throwable ex) {
            if (failures++ < 3) {
                System.out.println("TRACE of failure in AssignmentWithoutFenceE2ETest#assertShardingItemRunsAfterVersionWithoutFencesHasAssignedIt: " + ex);
                ex.printStackTrace(System.out);
                ChaosRegistryCenter.trace().forEach(System.out::println);
            }
            throw ex;
        }
    }
}
