package org.apache.shardingsphere.elasticjob.test.e2e.raw.failover;

import org.apache.shardingsphere.elasticjob.test.e2e.raw.ChaosRegistryCenter;
import org.junit.jupiter.api.RepeatedTest;

class FailoverOwnerReturnsChaosE2ETest extends FailoverOwnerReturnsE2ETest {
    
    private static int failures;

    @Override
    @RepeatedTest(40)
    void assertItemTakenBackOnceItsFailoverIsComplete() {
        ChaosRegistryCenter.clear();
        try {
            super.assertItemTakenBackOnceItsFailoverIsComplete();
        } catch (final Throwable ex) {
            if (failures++ < 3) {
                System.out.println("TRACE of failure in FailoverOwnerReturnsE2ETest#assertItemTakenBackOnceItsFailoverIsComplete: " + ex);
                ex.printStackTrace(System.out);
                ChaosRegistryCenter.trace().forEach(System.out::println);
            }
            throw ex;
        }
    }
}
