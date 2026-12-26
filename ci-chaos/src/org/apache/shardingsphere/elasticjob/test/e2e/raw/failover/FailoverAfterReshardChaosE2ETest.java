package org.apache.shardingsphere.elasticjob.test.e2e.raw.failover;

import org.apache.shardingsphere.elasticjob.test.e2e.raw.ChaosRegistryCenter;
import org.junit.jupiter.api.RepeatedTest;

class FailoverAfterReshardChaosE2ETest extends FailoverAfterReshardE2ETest {
    
    private static int failures;

    @Override
    @RepeatedTest(100000)
    void assertFailoverRunsOnceAfterReshardAndReregistration() {
        ChaosRegistryCenter.clear();
        try {
            super.assertFailoverRunsOnceAfterReshardAndReregistration();
        } catch (final Throwable ex) {
            if (failures++ < 3) {
                System.out.println("TRACE of failure in FailoverAfterReshardE2ETest#assertFailoverRunsOnceAfterReshardAndReregistration: " + ex);
                ex.printStackTrace(System.out);
                ChaosRegistryCenter.trace().forEach(System.out::println);
            }
            throw ex;
        }
    }
    
    @Override
    void assertReshardKeepsFailoverFlagOfCrashedItem() {
    }
}
