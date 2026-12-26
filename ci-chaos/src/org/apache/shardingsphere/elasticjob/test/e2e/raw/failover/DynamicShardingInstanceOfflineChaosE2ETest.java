package org.apache.shardingsphere.elasticjob.test.e2e.raw.failover;

import org.apache.shardingsphere.elasticjob.test.e2e.raw.ChaosRegistryCenter;
import org.junit.jupiter.api.RepeatedTest;

class DynamicShardingInstanceOfflineChaosE2ETest extends DynamicShardingInstanceOfflineE2ETest {
    
    private static int failures;

    @Override
    @RepeatedTest(20)
    void assertItemExecutedByLocalInstanceWithinBoundedTimeAfterOtherInstanceGoesOffline() {
        ChaosRegistryCenter.clear();
        try {
            super.assertItemExecutedByLocalInstanceWithinBoundedTimeAfterOtherInstanceGoesOffline();
        } catch (final Throwable ex) {
            if (failures++ < 3) {
                System.out.println("TRACE of failure in DynamicShardingInstanceOfflineE2ETest#assertItemExecutedByLocalInstanceWithinBoundedTimeAfterOtherInstanceGoesOffline: " + ex);
                ex.printStackTrace(System.out);
                ChaosRegistryCenter.trace().forEach(System.out::println);
            }
            throw ex;
        }
    }
    
    @Override
    @RepeatedTest(20)
    void assertFailedOverItemExecutedByLocalInstanceWithinBoundedTimeAfterOtherInstanceGoesOffline() {
        ChaosRegistryCenter.clear();
        try {
            super.assertFailedOverItemExecutedByLocalInstanceWithinBoundedTimeAfterOtherInstanceGoesOffline();
        } catch (final Throwable ex) {
            if (failures++ < 3) {
                System.out.println("TRACE of failure in DynamicShardingInstanceOfflineE2ETest#assertFailedOverItemExecutedByLocalInstanceWithinBoundedTimeAfterOtherInstanceGoesOffline: " + ex);
                ex.printStackTrace(System.out);
                ChaosRegistryCenter.trace().forEach(System.out::println);
            }
            throw ex;
        }
    }
}
