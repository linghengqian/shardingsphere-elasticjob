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

import org.apache.curator.test.InstanceSpec;
import org.apache.curator.test.TestingServer;
import org.apache.shardingsphere.elasticjob.api.JobConfiguration;
import org.apache.shardingsphere.elasticjob.bootstrap.type.ScheduleJobBootstrap;
import org.apache.shardingsphere.elasticjob.kernel.internal.snapshot.SnapshotService;
import org.apache.shardingsphere.elasticjob.lifecycle.api.JobOperateAPI;
import org.apache.shardingsphere.elasticjob.lifecycle.internal.operate.JobOperateAPIImpl;
import org.apache.shardingsphere.elasticjob.reg.base.CoordinatorRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.zookeeper.ZookeeperConfiguration;
import org.apache.shardingsphere.elasticjob.reg.zookeeper.ZookeeperRegistryCenter;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.ExecutionRecorder;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.RecordingSimpleJob;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@code JobOperateAPI#trigger} and {@code JobOperateAPI#dump} against a running job, the two operations which the other native tests of the lifecycle API skip.
 */
@Timeout(180)
class LifecycleTriggerAndDumpTest {
    
    @Test
    void assertTriggerAndDump() throws Exception {
        String jobName = "nativeTriggerAndDumpJob";
        try (TestingServer testingServer = new TestingServer()) {
            CoordinatorRegistryCenter jobRegCenter = new ZookeeperRegistryCenter(new ZookeeperConfiguration(testingServer.getConnectString(), "elasticjob-test-native-trigger-dump"));
            jobRegCenter.init();
            CoordinatorRegistryCenter operateRegCenter = new ZookeeperRegistryCenter(new ZookeeperConfiguration(testingServer.getConnectString(), "elasticjob-test-native-trigger-dump"));
            operateRegCenter.init();
            ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(jobRegCenter, new RecordingSimpleJob(),
                    JobConfiguration.newBuilder(jobName, 2).cron("0 0 0 1 1 ?").shardingItemParameters("0=a,1=b").build());
            SnapshotService snapshotService = null;
            try {
                jobBootstrap.schedule();
                JobOperateAPI jobOperateAPI = new JobOperateAPIImpl(operateRegCenter);
                assertTrue(ExecutionRecorder.getContexts(jobName).isEmpty());
                jobOperateAPI.trigger(jobName);
                ExecutionRecorder.awaitContexts(jobName, 2);
                int dumpPort = InstanceSpec.getRandomPort();
                snapshotService = new SnapshotService(jobRegCenter, dumpPort);
                snapshotService.listen();
                String dump = jobOperateAPI.dump(jobName, "127.0.0.1", dumpPort);
                assertThat(dump, containsString("/" + jobName + "/config"));
                assertThat(dump, containsString("/" + jobName + "/servers"));
            } finally {
                if (null != snapshotService) {
                    snapshotService.close();
                }
                jobBootstrap.shutdown();
                operateRegCenter.close();
                jobRegCenter.close();
            }
        }
    }
}
