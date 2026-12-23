/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.shardingsphere.elasticjob.test.natived.it.coverage;

import org.apache.curator.test.TestingServer;
import org.apache.shardingsphere.elasticjob.api.JobConfiguration;
import org.apache.shardingsphere.elasticjob.bootstrap.type.OneOffJobBootstrap;
import org.apache.shardingsphere.elasticjob.bootstrap.type.ScheduleJobBootstrap;
import org.apache.shardingsphere.elasticjob.kernel.internal.schedule.JobRegistry;
import org.apache.shardingsphere.elasticjob.reg.base.CoordinatorRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryConfiguration;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.zookeeper.ZookeeperConfiguration;
import org.apache.shardingsphere.elasticjob.reg.zookeeper.ZookeeperRegistryCenter;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.ExecutionRecorder;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.RecordingSimpleJob;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@code JobBootstrap#remove} in the native image.
 */
@Timeout(180)
class JobRemoveTest {
    
    @Test
    void assertRemoveScheduleJobInMemoryRegistryCenter() {
        CoordinatorRegistryCenter regCenter = new MemoryRegistryCenter(new MemoryConfiguration("elasticjob-test-native-remove-memory"));
        regCenter.init();
        try {
            assertRemoveScheduleJob(regCenter, "nativeRemoveMemoryScheduleJob");
            assertRemoveOneOffJob(regCenter, "nativeRemoveMemoryOneOffJob");
        } finally {
            regCenter.close();
        }
    }
    
    @Test
    void assertRemoveScheduleJobInZookeeperRegistryCenter() throws Exception {
        try (TestingServer testingServer = new TestingServer()) {
            CoordinatorRegistryCenter regCenter = new ZookeeperRegistryCenter(new ZookeeperConfiguration(testingServer.getConnectString(), "elasticjob-test-native-remove-zookeeper"));
            regCenter.init();
            try {
                assertRemoveScheduleJob(regCenter, "nativeRemoveZookeeperScheduleJob");
                assertRemoveOneOffJob(regCenter, "nativeRemoveZookeeperOneOffJob");
            } finally {
                regCenter.close();
            }
        }
    }
    
    private void assertRemoveScheduleJob(final CoordinatorRegistryCenter regCenter, final String jobName) {
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, new RecordingSimpleJob(),
                JobConfiguration.newBuilder(jobName, 2).cron("0/1 * * * * ?").shardingItemParameters("0=a,1=b").build());
        jobBootstrap.schedule();
        ExecutionRecorder.awaitContexts(jobName, 2);
        assertTrue(regCenter.isExisted("/" + jobName + "/config"));
        jobBootstrap.remove();
        assertFalse(regCenter.isExisted("/" + jobName));
        assertTrue(JobRegistry.getInstance().isShutdown(jobName));
        assertDoesNotThrow(jobBootstrap::remove);
        assertDoesNotThrow(jobBootstrap::shutdown);
    }
    
    private void assertRemoveOneOffJob(final CoordinatorRegistryCenter regCenter, final String jobName) {
        OneOffJobBootstrap jobBootstrap = new OneOffJobBootstrap(regCenter, new RecordingSimpleJob(), JobConfiguration.newBuilder(jobName, 2).shardingItemParameters("0=a,1=b").build());
        jobBootstrap.execute();
        ExecutionRecorder.awaitContexts(jobName, 2);
        assertTrue(regCenter.isExisted("/" + jobName + "/config"));
        jobBootstrap.remove();
        assertFalse(regCenter.isExisted("/" + jobName));
        assertDoesNotThrow(jobBootstrap::remove);
    }
}
