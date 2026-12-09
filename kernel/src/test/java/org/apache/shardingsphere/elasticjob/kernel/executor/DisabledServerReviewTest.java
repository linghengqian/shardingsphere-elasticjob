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


package org.apache.shardingsphere.elasticjob.kernel.executor;

import org.apache.shardingsphere.elasticjob.api.JobConfiguration;
import org.apache.shardingsphere.elasticjob.kernel.executor.facade.ShardingJobFacade;
import org.apache.shardingsphere.elasticjob.kernel.executor.facade.SingleShardingJobFacade;
import org.apache.shardingsphere.elasticjob.kernel.fixture.executor.ClassedFooJobExecutor;
import org.apache.shardingsphere.elasticjob.kernel.fixture.job.FooJob;
import org.apache.shardingsphere.elasticjob.kernel.internal.config.ConfigurationService;
import org.apache.shardingsphere.elasticjob.kernel.internal.context.TaskContext;
import org.apache.shardingsphere.elasticjob.kernel.internal.failover.FailoverService;
import org.apache.shardingsphere.elasticjob.kernel.internal.instance.InstanceService;
import org.apache.shardingsphere.elasticjob.kernel.internal.schedule.JobRegistry;
import org.apache.shardingsphere.elasticjob.kernel.internal.server.ServerService;
import org.apache.shardingsphere.elasticjob.kernel.internal.sharding.ExecutionContextService;
import org.apache.shardingsphere.elasticjob.kernel.internal.sharding.ExecutionService;
import org.apache.shardingsphere.elasticjob.kernel.internal.sharding.JobInstance;
import org.apache.shardingsphere.elasticjob.kernel.internal.sharding.ShardingService;
import org.apache.shardingsphere.elasticjob.kernel.internal.storage.JobNodeStorage;
import org.apache.shardingsphere.elasticjob.spi.executor.ExecutionType;
import org.apache.shardingsphere.elasticjob.spi.listener.param.ShardingContexts;
import org.apache.shardingsphere.elasticjob.test.util.ReflectionUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Collections;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DisabledServerReviewTest {
    
    private static final String JOB_NAME = "test_job";
    
    private static final String DISABLED_IP = "192.168.1.2";
    
    private static final String ENABLED_IP = "192.168.1.3";
    
    @Mock
    private FooJob fooJob;
    
    @Mock
    private ClassedFooJobExecutor jobItemExecutor;
    
    @Mock
    private ConfigurationService configService;
    
    @Mock
    private ShardingService shardingService;
    
    @Mock
    private ExecutionContextService executionContextService;
    
    @Mock
    private ExecutionService executionService;
    
    @Mock
    private FailoverService failoverService;
    
    @Mock
    private ServerService serverService;
    
    @Mock
    private InstanceService instanceService;
    
    @Mock
    private JobNodeStorage jobNodeStorage;
    
    @AfterEach
    void tearDown() {
        JobRegistry.getInstance().shutdown(JOB_NAME);
    }
    
    @Test
    void assertClaimedFailoverItemIsCompletedWhenServerIsDisabled() {
        JobRegistry.getInstance().addJobInstance(JOB_NAME, new JobInstance(DISABLED_IP + "@-@1"));
        ShardingJobFacade facade = ShardingJobFacade.createWithTracingConfigurations(null, JOB_NAME, Collections.emptyList(), Collections.emptyList());
        ReflectionUtils.setFieldValue(facade, "configService", configService);
        ReflectionUtils.setFieldValue(facade, "shardingService", shardingService);
        ReflectionUtils.setFieldValue(facade, "executionContextService", executionContextService);
        ReflectionUtils.setFieldValue(facade, "executionService", executionService);
        ReflectionUtils.setFieldValue(facade, "failoverService", failoverService);
        ReflectionUtils.setSuperclassFieldValue(facade, "configService", configService);
        ReflectionUtils.setSuperclassFieldValue(facade, "shardingService", shardingService);
        ReflectionUtils.setSuperclassFieldValue(facade, "executionContextService", executionContextService);
        ReflectionUtils.setSuperclassFieldValue(facade, "executionService", executionService);
        ReflectionUtils.setSuperclassFieldValue(facade, "failoverService", failoverService);
        ReflectionUtils.setSuperclassFieldValue(facade, "serverService", serverService);
        JobConfiguration jobConfig = JobConfiguration.newBuilder(JOB_NAME, 1).cron("0/1 * * * * ?").failover(true).monitorExecution(true).misfire(false)
                .jobErrorHandlerType("FOO").build();
        when(configService.load(true)).thenReturn(jobConfig);
        when(serverService.isEnableServer(DISABLED_IP)).thenReturn(false);
        // This instance claimed item 0 in the failover node, as the disabled server still can.
        when(failoverService.getLocalFailoverItems()).thenReturn(Collections.singletonList(0));
        ShardingContexts shardingContexts = new ShardingContexts(new TaskContext(JOB_NAME, Collections.singletonList(0), ExecutionType.FAILOVER).getId(),
                JOB_NAME, 1, "", Collections.singletonMap(0, ""));
        when(executionContextService.getJobShardingContext(Collections.singletonList(0), ExecutionType.FAILOVER)).thenReturn(shardingContexts);
        ElasticJobExecutor executor = new ElasticJobExecutor(fooJob, jobConfig, facade);
        ReflectionUtils.setFieldValue(executor, "jobItemExecutor", jobItemExecutor);
        executor.execute();
        verify(failoverService).updateFailoverComplete(any());
    }
    
    @Test
    void assertSingleShardingHolderHandsOverWhenServerIsDisabled() {
        JobRegistry.getInstance().addJobInstance(JOB_NAME, new JobInstance(DISABLED_IP + "@-@1"));
        SingleShardingJobFacade facade = SingleShardingJobFacade.createWithTracingConfigurations(null, JOB_NAME, Collections.emptyList(), Collections.emptyList());
        ReflectionUtils.setFieldValue(facade, "configService", configService);
        ReflectionUtils.setFieldValue(facade, "shardingService", shardingService);
        ReflectionUtils.setFieldValue(facade, "executionContextService", executionContextService);
        ReflectionUtils.setFieldValue(facade, "executionService", executionService);
        ReflectionUtils.setFieldValue(facade, "failoverService", failoverService);
        ReflectionUtils.setFieldValue(facade, "jobNodeStorage", jobNodeStorage);
        ReflectionUtils.setFieldValue(facade, "instanceService", instanceService);
        ReflectionUtils.setSuperclassFieldValue(facade, "configService", configService);
        ReflectionUtils.setSuperclassFieldValue(facade, "shardingService", shardingService);
        ReflectionUtils.setSuperclassFieldValue(facade, "executionContextService", executionContextService);
        ReflectionUtils.setSuperclassFieldValue(facade, "executionService", executionService);
        ReflectionUtils.setSuperclassFieldValue(facade, "failoverService", failoverService);
        ReflectionUtils.setSuperclassFieldValue(facade, "serverService", serverService);
        JobConfiguration jobConfig = JobConfiguration.newBuilder(JOB_NAME, 1).cron("0/1 * * * * ?").jobErrorHandlerType("FOO").build();
        when(configService.load(true)).thenReturn(jobConfig);
        // The disabled server is the holder of the single sharding baton.
        when(jobNodeStorage.getJobNodeDataDirectly("next-job-instance-ip")).thenReturn(DISABLED_IP);
        when(serverService.isEnableServer(DISABLED_IP)).thenReturn(false);
        when(instanceService.getAvailableJobInstances()).thenReturn(Collections.singletonList(new JobInstance(ENABLED_IP + "@-@1")));
        ShardingContexts shardingContexts = new ShardingContexts(new TaskContext(JOB_NAME, Collections.singletonList(0), ExecutionType.READY).getId(),
                JOB_NAME, 1, "", Collections.singletonMap(0, ""));
        when(executionContextService.getJobShardingContext(Collections.singletonList(0))).thenReturn(shardingContexts);
        ElasticJobExecutor executor = new ElasticJobExecutor(fooJob, jobConfig, facade);
        ReflectionUtils.setFieldValue(executor, "jobItemExecutor", jobItemExecutor);
        executor.execute();
        verify(jobNodeStorage).fillEphemeralJobNode("next-job-instance-ip", ENABLED_IP);
    }
}
