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
import org.apache.shardingsphere.elasticjob.reg.base.CoordinatorRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryConfiguration;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryRegistryCenter;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.AuditSpiElasticJobListener;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.AuditSpiJobErrorHandler;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.AuditSpiJobShardingStrategy;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.AuditSpiThreadPoolSizeProvider;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.ExecutionRecorder;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.FailingSimpleJob;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.RecordingSimpleJob;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that the extension points of a user module, which are registered through SPI, are found and used in the native image.
 */
@Timeout(180)
class CustomSpiJobTest {
    
    @Test
    void assertListenerShardingStrategyThreadPoolAndErrorHandlerOfUser() {
        CoordinatorRegistryCenter regCenter = new MemoryRegistryCenter(new MemoryConfiguration("elasticjob-test-native-custom-spi"));
        regCenter.init();
        String jobName = "nativeCustomSpiJob";
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, new FailingSimpleJob(),
                JobConfiguration.newBuilder(jobName, 3)
                        .cron("0/1 * * * * ?")
                        .shardingItemParameters("0=a,1=b,2=c")
                        .jobShardingStrategyType(AuditSpiJobShardingStrategy.TYPE)
                        .jobExecutorThreadPoolSizeProviderType(AuditSpiThreadPoolSizeProvider.TYPE)
                        .jobErrorHandlerType(AuditSpiJobErrorHandler.TYPE)
                        .jobListenerTypes(AuditSpiElasticJobListener.TYPE)
                        .build());
        try {
            jobBootstrap.schedule();
            ExecutionRecorder.awaitEvent(jobName, "listener-before");
            ExecutionRecorder.awaitEvent(jobName, "listener-after");
            ExecutionRecorder.awaitEvent(jobName, "error:");
            ExecutionRecorder.awaitEvent(jobName, "strategy:");
            ExecutionRecorder.awaitEvent(AuditSpiThreadPoolSizeProvider.EVENT_KEY, "size");
            assertTrue(ExecutionRecorder.getEvents(jobName).contains("error:" + FailingSimpleJob.FAILURE_MESSAGE));
            assertTrue(ExecutionRecorder.getEvents(jobName).contains("strategy:3"));
            assertEquals(3, ExecutionRecorder.getContexts(jobName).stream().map(each -> each.getShardingItem()).distinct().count());
        } finally {
            jobBootstrap.shutdown();
            regCenter.close();
        }
    }
    
    @Test
    void assertListenerOfUserOnJobWithoutFailure() {
        CoordinatorRegistryCenter regCenter = new MemoryRegistryCenter(new MemoryConfiguration("elasticjob-test-native-custom-spi-listener"));
        regCenter.init();
        String jobName = "nativeCustomSpiListenerJob";
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, new RecordingSimpleJob(),
                JobConfiguration.newBuilder(jobName, 1)
                        .cron("0/1 * * * * ?")
                        .jobListenerTypes(AuditSpiElasticJobListener.TYPE)
                        .build());
        try {
            jobBootstrap.schedule();
            ExecutionRecorder.awaitEvent(jobName, "listener-after");
            ExecutionRecorder.awaitContexts(jobName, 1);
        } finally {
            jobBootstrap.shutdown();
            regCenter.close();
        }
    }
}
