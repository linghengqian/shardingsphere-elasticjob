package org.apache.shardingsphere.elasticjob.test.e2e.raw.failover;

import org.apache.shardingsphere.elasticjob.test.e2e.raw.ChaosRegistryCenter;
import org.junit.jupiter.api.RepeatedTest;

class FailoverTakerSessionExpiredChaosE2ETest extends FailoverTakerSessionExpiredE2ETest {
    
    private static int failures;

    @Override
    @RepeatedTest(40)
    void assertItemTakenOverWithoutReconciliationWhenTakerSessionExpires() {
        ChaosRegistryCenter.clear();
        try {
            super.assertItemTakenOverWithoutReconciliationWhenTakerSessionExpires();
        } catch (final Throwable ex) {
            if (failures++ < 3) {
                System.out.println("TRACE of failure in FailoverTakerSessionExpiredE2ETest#assertItemTakenOverWithoutReconciliationWhenTakerSessionExpires: " + ex);
                ex.printStackTrace(System.out);
                ChaosRegistryCenter.trace().forEach(System.out::println);
            }
            throw ex;
        }
    }
}
