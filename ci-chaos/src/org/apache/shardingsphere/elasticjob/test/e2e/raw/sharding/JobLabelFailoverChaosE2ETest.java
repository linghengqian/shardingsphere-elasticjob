package org.apache.shardingsphere.elasticjob.test.e2e.raw.sharding;

import org.apache.shardingsphere.elasticjob.test.e2e.raw.ChaosRegistryCenter;
import org.junit.jupiter.api.RepeatedTest;

class JobLabelFailoverChaosE2ETest extends JobLabelFailoverE2ETest {
    
    private static int failures;

    @Override
    @RepeatedTest(8)
    void assertCrashedItemFlaggedByOthersIsTakenOverByOnlineJobInstanceWithJobLabel() throws java.io.IOException, InterruptedException {
        ChaosRegistryCenter.clear();
        try {
            super.assertCrashedItemFlaggedByOthersIsTakenOverByOnlineJobInstanceWithJobLabel();
        } catch (final Throwable ex) {
            if (failures++ < 3) {
                System.out.println("TRACE of failure in JobLabelFailoverE2ETest#assertCrashedItemFlaggedByOthersIsTakenOverByOnlineJobInstanceWithJobLabel: " + ex);
                ex.printStackTrace(System.out);
                ChaosRegistryCenter.trace().forEach(System.out::println);
            }
            throw ex;
        }
    }
    
    @Override
    @RepeatedTest(8)
    void assertCrashedItemIsTakenOverByOnlineJobInstanceWithJobLabelWhenSessionExpires() throws java.io.IOException, InterruptedException {
        ChaosRegistryCenter.clear();
        try {
            super.assertCrashedItemIsTakenOverByOnlineJobInstanceWithJobLabelWhenSessionExpires();
        } catch (final Throwable ex) {
            if (failures++ < 3) {
                System.out.println("TRACE of failure in JobLabelFailoverE2ETest#assertCrashedItemIsTakenOverByOnlineJobInstanceWithJobLabelWhenSessionExpires: " + ex);
                ex.printStackTrace(System.out);
                ChaosRegistryCenter.trace().forEach(System.out::println);
            }
            throw ex;
        }
    }
    
    @Override
    @RepeatedTest(8)
    void assertCrashedItemWaitsForJobInstanceWithJobLabelAndIsTakenOverWhenItIsOnline() throws java.io.IOException, InterruptedException {
        ChaosRegistryCenter.clear();
        try {
            super.assertCrashedItemWaitsForJobInstanceWithJobLabelAndIsTakenOverWhenItIsOnline();
        } catch (final Throwable ex) {
            if (failures++ < 3) {
                System.out.println("TRACE of failure in JobLabelFailoverE2ETest#assertCrashedItemWaitsForJobInstanceWithJobLabelAndIsTakenOverWhenItIsOnline: " + ex);
                ex.printStackTrace(System.out);
                ChaosRegistryCenter.trace().forEach(System.out::println);
            }
            throw ex;
        }
    }
}
