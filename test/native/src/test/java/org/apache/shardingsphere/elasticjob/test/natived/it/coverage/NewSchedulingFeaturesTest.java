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

import org.apache.shardingsphere.elasticjob.api.JobConfiguration;
import org.apache.shardingsphere.elasticjob.bootstrap.type.ScheduleJobBootstrap;
import org.apache.shardingsphere.elasticjob.kernel.internal.schedule.JobRegistry;
import org.apache.shardingsphere.elasticjob.reg.base.CoordinatorRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryConfiguration;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryRegistryCenter;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.BlockUntilInterruptedSimpleJob;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.ExecutionRecorder;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.RecordingSimpleJob;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the scheduling features added in 3.0.6 in the native image: execution timeout, fixed rate, and shutdown after the last fire.
 */
@Timeout(180)
class NewSchedulingFeaturesTest {
    
    @Test
    void assertExecutionTimeoutInterruptsTheItem() {
        String jobName = "nativeExecutionTimeoutJob";
        CoordinatorRegistryCenter regCenter = createRegCenter("elasticjob-test-native-timeout");
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, new BlockUntilInterruptedSimpleJob(),
                JobConfiguration.newBuilder(jobName, 1).cron("0/1 * * * * ?").executionTimeoutMillis(300L).build());
        try {
            jobBootstrap.schedule();
            Awaitility.await().atMost(Duration.ofSeconds(60)).until(() -> ExecutionRecorder.countEvents(jobName, "interrupted") >= 2);
        } finally {
            jobBootstrap.shutdown();
            regCenter.close();
        }
    }
    
    @Test
    void assertFixedRateTriggersTheJobRepeatedly() {
        String jobName = "nativeFixedRateJob";
        CoordinatorRegistryCenter regCenter = createRegCenter("elasticjob-test-native-fixed-rate");
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, new RecordingSimpleJob(), JobConfiguration.newBuilder(jobName, 1).fixedRateMillis(250L).build());
        try {
            jobBootstrap.schedule();
            ExecutionRecorder.awaitContexts(jobName, 5);
        } finally {
            jobBootstrap.shutdown();
            regCenter.close();
        }
    }
    
    @Test
    void assertJobShutsDownAfterLastFire() {
        String jobName = "nativeLastFireJob";
        CoordinatorRegistryCenter regCenter = createRegCenter("elasticjob-test-native-last-fire");
        LocalDateTime fireTime = LocalDateTime.now().plusSeconds(4L);
        String cron = String.format("%d %d %d %d %d ? %d", fireTime.getSecond(), fireTime.getMinute(), fireTime.getHour(), fireTime.getDayOfMonth(), fireTime.getMonthValue(), fireTime.getYear());
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, new RecordingSimpleJob(), JobConfiguration.newBuilder(jobName, 1).cron(cron).shutdownAfterLastFire(true).build());
        try {
            jobBootstrap.schedule();
            Awaitility.await().atMost(Duration.ofSeconds(60)).until(() -> JobRegistry.getInstance().isShutdown(jobName));
            assertTrue(ExecutionRecorder.getContexts(jobName).size() >= 1);
        } finally {
            jobBootstrap.shutdown();
            regCenter.close();
        }
    }
    
    @Test
    void assertTimeZoneJobRuns() {
        String jobName = "nativeTimeZoneJob";
        CoordinatorRegistryCenter regCenter = createRegCenter("elasticjob-test-native-time-zone");
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, new RecordingSimpleJob(),
                JobConfiguration.newBuilder(jobName, 1).cron("0/1 * * * * ?").timeZone("GMT+08:00").build());
        try {
            jobBootstrap.schedule();
            ExecutionRecorder.awaitContexts(jobName, 2);
        } finally {
            jobBootstrap.shutdown();
            regCenter.close();
        }
    }
    
    private CoordinatorRegistryCenter createRegCenter(final String namespace) {
        CoordinatorRegistryCenter result = new MemoryRegistryCenter(new MemoryConfiguration(namespace));
        result.init();
        return result;
    }
}
