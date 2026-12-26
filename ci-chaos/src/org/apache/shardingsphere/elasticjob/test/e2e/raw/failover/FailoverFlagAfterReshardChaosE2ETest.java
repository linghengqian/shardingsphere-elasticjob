package org.apache.shardingsphere.elasticjob.test.e2e.raw.failover;

import org.apache.shardingsphere.elasticjob.test.e2e.raw.ChaosRegistryCenter;
import org.junit.jupiter.api.RepeatedTest;

class FailoverFlagAfterReshardChaosE2ETest extends FailoverAfterReshardE2ETest {
    
    private static int failures;

    @Override
    @RepeatedTest(100000)
    void assertReshardKeepsFailoverFlagOfCrashedItem() {
        ChaosRegistryCenter.clear();
        try {
            super.assertReshardKeepsFailoverFlagOfCrashedItem();
        } catch (final Throwable ex) {
            if (failures++ < 3) {
                System.out.println("TRACE of failure in FailoverAfterReshardE2ETest#assertReshardKeepsFailoverFlagOfCrashedItem: " + ex);
                ex.printStackTrace(System.out);
                ChaosRegistryCenter.trace().forEach(System.out::println);
            }
            throw ex;
        }
    }
    
    @Override
    void assertFailoverRunsOnceAfterReshardAndReregistration() {
    }
}
