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
import org.apache.shardingsphere.elasticjob.simple.job.SimpleJob;
import org.apache.shardingsphere.elasticjob.spi.executor.item.param.ShardingContext;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.ExecutionRecorder;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.FailingSimpleJob;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.RecordingSimpleJob;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.Arrays;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies that every type of the sharding strategies, the executor thread pool size providers and the error handlers which ElasticJob provides is found by its name in the native image.
 */
@Timeout(300)
class BuiltInSpiTypesTest {
    
    @Test
    void assertShardingStrategies() {
        for (String each : Arrays.asList("AVG_ALLOCATION", "ODEVITY", "ROUND_ROBIN", "SINGLE_SHARDING_BALANCE")) {
            assertAllItemsAreExecuted("nativeBuiltInStrategy" + each, new RecordingSimpleJob(), builder -> builder.jobShardingStrategyType(each));
        }
    }
    
    @Test
    void assertExecutorThreadPoolSizeProviders() {
        for (String each : Arrays.asList("CPU", "SINGLE_THREAD")) {
            assertAllItemsAreExecuted("nativeBuiltInPool" + each, new RecordingSimpleJob(), builder -> builder.jobExecutorThreadPoolSizeProviderType(each));
        }
    }
    
    @Test
    void assertErrorHandlers() {
        for (String each : Arrays.asList("LOG", "THROW", "IGNORE")) {
            assertAllItemsAreExecuted("nativeBuiltInErrorHandler" + each, new FailingSimpleJob(), builder -> builder.jobErrorHandlerType(each));
        }
    }
    
    private void assertAllItemsAreExecuted(final String jobName, final SimpleJob job, final UnaryOperator<JobConfiguration.Builder> customizer) {
        CoordinatorRegistryCenter regCenter = new MemoryRegistryCenter(new MemoryConfiguration("elasticjob-test-native-" + jobName));
        regCenter.init();
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, job,
                customizer.apply(JobConfiguration.newBuilder(jobName, 3).cron("0/1 * * * * ?").shardingItemParameters("0=a,1=b,2=c")).build());
        try {
            jobBootstrap.schedule();
            ExecutionRecorder.awaitContexts(jobName, 6);
            assertEquals(3, ExecutionRecorder.getContexts(jobName).stream().map(ShardingContext::getShardingItem).collect(Collectors.toSet()).size());
        } finally {
            jobBootstrap.shutdown();
            regCenter.close();
        }
    }
}
