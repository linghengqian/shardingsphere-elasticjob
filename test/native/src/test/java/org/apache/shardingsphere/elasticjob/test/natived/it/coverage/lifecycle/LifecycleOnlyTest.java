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

package org.apache.shardingsphere.elasticjob.test.natived.it.coverage.lifecycle;

import org.apache.curator.test.TestingServer;
import org.apache.shardingsphere.elasticjob.api.JobConfiguration;
import org.apache.shardingsphere.elasticjob.kernel.internal.config.JobConfigurationPOJO;
import org.apache.shardingsphere.elasticjob.lifecycle.api.JobConfigurationAPI;
import org.apache.shardingsphere.elasticjob.lifecycle.api.JobOperateAPI;
import org.apache.shardingsphere.elasticjob.lifecycle.api.JobStatisticsAPI;
import org.apache.shardingsphere.elasticjob.lifecycle.api.ServerStatisticsAPI;
import org.apache.shardingsphere.elasticjob.lifecycle.api.ShardingStatisticsAPI;
import org.apache.shardingsphere.elasticjob.lifecycle.domain.JobBriefInfo;
import org.apache.shardingsphere.elasticjob.lifecycle.domain.ServerBriefInfo;
import org.apache.shardingsphere.elasticjob.lifecycle.domain.ShardingInfo;
import org.apache.shardingsphere.elasticjob.lifecycle.internal.operate.JobOperateAPIImpl;
import org.apache.shardingsphere.elasticjob.lifecycle.internal.reg.RegistryCenterFactory;
import org.apache.shardingsphere.elasticjob.lifecycle.internal.settings.JobConfigurationAPIImpl;
import org.apache.shardingsphere.elasticjob.lifecycle.internal.statistics.JobStatisticsAPIImpl;
import org.apache.shardingsphere.elasticjob.lifecycle.internal.statistics.ServerStatisticsAPIImpl;
import org.apache.shardingsphere.elasticjob.lifecycle.internal.statistics.ShardingStatisticsAPIImpl;
import org.apache.shardingsphere.elasticjob.reg.base.CoordinatorRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.zookeeper.ZookeeperRegistryCenter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.Collection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the lifecycle API in a process which runs no job, like a tool which manages the jobs of other processes.
 * The nodes of a job are written to the registry center as the job process writes them, and each test is meant to run alone in its own native image,
 * because the other tests would reach classes which the reachability metadata uses as conditions.
 */
@Timeout(180)
class LifecycleOnlyTest {
    
    private static final String NAMESPACE = "elasticjob-test-native-lifecycle-only";
    
    private static final String JOB_NAME = "lifecycleOnlyJob";
    
    private static final String SERVER_IP = "192.0.2.55";
    
    private static final String INSTANCE_ID = SERVER_IP + "@-@4242-abcd1234";
    
    private static final String JOB_ROOT = "/" + JOB_NAME;
    
    private static final String CONFIG = "cron: 0/1 * * * * ?\ndescription: lifecycle only\ndisabled: false\nfailover: true\njobExtraConfigurations:\n"
            + "- !!org.apache.shardingsphere.elasticjob.kernel.tracing.yaml.YamlTracingConfiguration\n"
            + "  tracingStorageConfiguration: !!org.apache.shardingsphere.elasticjob.tracing.rdb.yaml.YamlDataSourceConfiguration\n"
            + "    dataSourceClassName: com.zaxxer.hikari.HikariDataSource\n    props:\n      password: ''\n      driverClassName: org.h2.Driver\n"
            + "      jdbcUrl: jdbc:h2:mem:lifecycle_only\n      username: sa\n  type: RDB\n"
            + "jobName: lifecycleOnlyJob\njobParameter: param\nlabel: alpha\nmaxTimeDiffSeconds: -1\nmaxWaitMillis: 60000\nmisfire: true\nmonitorExecution: true\noverwrite: false\n"
            + "reconcileIntervalMinutes: 10\nshardingItemParameters: 0=a,1=b\nshardingTotalCount: 2\nstaticSharding: false\n";
    
    private static final String INSTANCE = "jobInstanceId: " + INSTANCE_ID + "\nlabels: alpha,beta\nserverIp: " + SERVER_IP + "\n";
    
    @Test
    void assertRegistryCenterFactory() throws Exception {
        try (TestingServer testingServer = new TestingServer()) {
            CoordinatorRegistryCenter actual = RegistryCenterFactory.createCoordinatorRegistryCenter(testingServer.getConnectString(), NAMESPACE, null);
            try {
                assertInstanceOf(ZookeeperRegistryCenter.class, actual);
                actual.persist("/factory", "zookeeper");
                assertEquals("zookeeper", actual.get("/factory"));
            } finally {
                actual.close();
            }
        }
    }
    
    @Test
    void assertConfigurationApi() throws Exception {
        try (TestingServer testingServer = new TestingServer()) {
            CoordinatorRegistryCenter regCenter = createRegCenter(testingServer);
            try {
                seed(regCenter);
                JobConfigurationAPI jobConfigurationAPI = new JobConfigurationAPIImpl(regCenter);
                JobConfigurationPOJO pojo = jobConfigurationAPI.getJobConfiguration(JOB_NAME);
                assertNotNull(pojo);
                assertEquals(2, pojo.getShardingTotalCount());
                assertEquals("alpha", pojo.getLabel());
                JobConfiguration jobConfig = pojo.toJobConfiguration();
                assertEquals(1, jobConfig.getExtraConfigurations().size());
                pojo.setCron("0/5 * * * * ?");
                jobConfigurationAPI.updateJobConfiguration(pojo);
                assertEquals("0/5 * * * * ?", jobConfigurationAPI.getJobConfiguration(JOB_NAME).getCron());
                jobConfigurationAPI.removeJobConfiguration(JOB_NAME);
                assertNull(jobConfigurationAPI.getJobConfiguration(JOB_NAME));
            } finally {
                regCenter.close();
            }
        }
    }
    
    @Test
    void assertStatisticsApis() throws Exception {
        try (TestingServer testingServer = new TestingServer()) {
            CoordinatorRegistryCenter regCenter = createRegCenter(testingServer);
            try {
                seed(regCenter);
                JobStatisticsAPI jobStatisticsAPI = new JobStatisticsAPIImpl(regCenter);
                assertEquals(1, jobStatisticsAPI.getJobsTotalCount());
                JobBriefInfo jobBriefInfo = jobStatisticsAPI.getJobBriefInfo(JOB_NAME);
                assertNotNull(jobBriefInfo);
                assertEquals(1, jobBriefInfo.getInstanceCount());
                assertEquals(2, jobBriefInfo.getShardingTotalCount());
                assertEquals("0/1 * * * * ?", jobBriefInfo.getCron());
                assertEquals(1, jobStatisticsAPI.getAllJobsBriefInfo().size());
                assertEquals(1, jobStatisticsAPI.getJobsBriefInfo(SERVER_IP).size());
                ServerStatisticsAPI serverStatisticsAPI = new ServerStatisticsAPIImpl(regCenter);
                assertEquals(1, serverStatisticsAPI.getServersTotalCount());
                Collection<ServerBriefInfo> serverBriefInfos = serverStatisticsAPI.getAllServersBriefInfo();
                assertEquals(1, serverBriefInfos.size());
                ServerBriefInfo serverBriefInfo = serverBriefInfos.iterator().next();
                assertEquals(SERVER_IP, serverBriefInfo.getServerIp());
                assertEquals(1, serverBriefInfo.getInstancesNum());
                ShardingStatisticsAPI shardingStatisticsAPI = new ShardingStatisticsAPIImpl(regCenter);
                Collection<ShardingInfo> shardingInfos = shardingStatisticsAPI.getShardingInfo(JOB_NAME);
                assertEquals(2, shardingInfos.size());
                for (ShardingInfo each : shardingInfos) {
                    assertEquals(SERVER_IP, each.getServerIp());
                    assertEquals(INSTANCE_ID, each.getInstanceId());
                }
            } finally {
                regCenter.close();
            }
        }
    }
    
    @Test
    void assertOperateApi() throws Exception {
        try (TestingServer testingServer = new TestingServer()) {
            CoordinatorRegistryCenter regCenter = createRegCenter(testingServer);
            try {
                seed(regCenter);
                JobOperateAPI jobOperateAPI = new JobOperateAPIImpl(regCenter);
                jobOperateAPI.disable(JOB_NAME, SERVER_IP);
                assertEquals("DISABLED", regCenter.getDirectly(JOB_ROOT + "/servers/" + SERVER_IP));
                jobOperateAPI.enable(JOB_NAME, SERVER_IP);
                assertEquals("ENABLED", regCenter.getDirectly(JOB_ROOT + "/servers/" + SERVER_IP));
                jobOperateAPI.trigger(JOB_NAME);
                assertTrue(regCenter.isExisted(JOB_ROOT + "/trigger/" + INSTANCE_ID));
                jobOperateAPI.shutdown(JOB_NAME, SERVER_IP);
                assertFalse(regCenter.isExisted(JOB_ROOT + "/instances/" + INSTANCE_ID));
                jobOperateAPI.remove(JOB_NAME, SERVER_IP);
                assertFalse(regCenter.isExisted(JOB_ROOT + "/servers/" + SERVER_IP));
            } finally {
                regCenter.close();
            }
        }
    }
    
    private CoordinatorRegistryCenter createRegCenter(final TestingServer testingServer) {
        CoordinatorRegistryCenter result = RegistryCenterFactory.createCoordinatorRegistryCenter(testingServer.getConnectString(), NAMESPACE, null);
        assertInstanceOf(ZookeeperRegistryCenter.class, result);
        return result;
    }
    
    private void seed(final CoordinatorRegistryCenter regCenter) {
        regCenter.persist(JOB_ROOT, "org.apache.shardingsphere.elasticjob.test.natived.commons.audit.RecordingSimpleJob");
        regCenter.persist(JOB_ROOT + "/config", CONFIG);
        regCenter.persist(JOB_ROOT + "/servers/" + SERVER_IP, "ENABLED");
        regCenter.persist(JOB_ROOT + "/instances/" + INSTANCE_ID, INSTANCE);
        regCenter.persist(JOB_ROOT + "/sharding/0/instance", INSTANCE_ID);
        regCenter.persist(JOB_ROOT + "/sharding/1/instance", INSTANCE_ID);
        regCenter.persist(JOB_ROOT + "/leader/election/instance", INSTANCE_ID);
    }
}
