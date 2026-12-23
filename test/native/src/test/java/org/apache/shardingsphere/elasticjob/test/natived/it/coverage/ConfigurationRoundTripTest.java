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

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.apache.curator.test.TestingServer;
import org.apache.shardingsphere.elasticjob.api.JobConfiguration;
import org.apache.shardingsphere.elasticjob.api.JobExtraConfiguration;
import org.apache.shardingsphere.elasticjob.bootstrap.type.ScheduleJobBootstrap;
import org.apache.shardingsphere.elasticjob.kernel.internal.config.JobConfigurationPOJO;
import org.apache.shardingsphere.elasticjob.kernel.tracing.config.TracingConfiguration;
import org.apache.shardingsphere.elasticjob.lifecycle.internal.settings.JobConfigurationAPIImpl;
import org.apache.shardingsphere.elasticjob.reg.base.CoordinatorRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryConfiguration;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.zookeeper.ZookeeperConfiguration;
import org.apache.shardingsphere.elasticjob.reg.zookeeper.ZookeeperRegistryCenter;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.AuditSpiElasticJobListener;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.RecordingSimpleJob;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies that every property of a job configuration survives the YAML stored in the registry center, with the properties set to something other than their defaults.
 */
@Timeout(180)
class ConfigurationRoundTripTest {
    
    @Test
    void assertEveryPropertyInMemoryRegistryCenter() throws SQLException {
        CoordinatorRegistryCenter regCenter = new MemoryRegistryCenter(new MemoryConfiguration("elasticjob-test-native-round-trip-memory"));
        regCenter.init();
        try {
            assertRoundTrip(regCenter, "nativeRoundTripMemoryJob");
        } finally {
            regCenter.close();
        }
    }
    
    @Test
    void assertEveryPropertyInZookeeperRegistryCenter() throws Exception {
        try (TestingServer testingServer = new TestingServer()) {
            CoordinatorRegistryCenter regCenter = new ZookeeperRegistryCenter(new ZookeeperConfiguration(testingServer.getConnectString(), "elasticjob-test-native-round-trip-zookeeper"));
            regCenter.init();
            try {
                assertRoundTrip(regCenter, "nativeRoundTripZookeeperJob");
            } finally {
                regCenter.close();
            }
        }
    }
    
    private void assertRoundTrip(final CoordinatorRegistryCenter regCenter, final String jobName) throws SQLException {
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setDriverClassName("org.h2.Driver");
        hikariConfig.setJdbcUrl("jdbc:h2:mem:round_trip_" + jobName);
        hikariConfig.setUsername("sa");
        hikariConfig.setPassword("");
        hikariConfig.setMaximumPoolSize(3);
        try (HikariDataSource dataSource = new HikariDataSource(hikariConfig)) {
            JobConfiguration expected = JobConfiguration.newBuilder(jobName, 3)
                    .cron("0 0 3 * * ?")
                    .timeZone("GMT+08:00")
                    .shardingItemParameters("0=\u5317\u4EAC,1=Z\u00FCrich,2=\u6771\u4EAC")
                    .jobParameter("\u53C2\u6570 \u00FCn\u00EF")
                    .monitorExecution(true)
                    .failover(true)
                    .misfire(false)
                    .maxTimeDiffSeconds(7)
                    .reconcileIntervalMinutes(3)
                    .jobShardingStrategyType("ROUND_ROBIN")
                    .jobExecutorThreadPoolSizeProviderType("SINGLE_THREAD")
                    .jobErrorHandlerType("IGNORE")
                    .jobListenerTypes(AuditSpiElasticJobListener.TYPE)
                    .addExtraConfigurations(new TracingConfiguration<>("RDB", dataSource))
                    .description("\u8BF4\u660E with \u00FCn\u00EF")
                    .setProperty("native.key", "value")
                    .setProperty("native.\u4E2D\u6587", "\u503C")
                    .disabled(true)
                    .overwrite(true)
                    .label("alpha,beta")
                    .staticSharding(true)
                    .maxWaitMillis(1234L)
                    .shutdownAfterLastFire(true)
                    .executionTimeoutMillis(5678L)
                    .build();
            ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, new RecordingSimpleJob(), expected);
            try {
                JobConfigurationPOJO pojo = new JobConfigurationAPIImpl(regCenter).getJobConfiguration(jobName);
                assertNotNull(pojo);
                assertEquals(expected.getJobName(), pojo.getJobName());
                assertConfiguration(expected, pojo.toJobConfiguration());
            } finally {
                jobBootstrap.shutdown();
            }
        }
    }
    
    private void assertConfiguration(final JobConfiguration expected, final JobConfiguration actual) throws SQLException {
        assertEquals(expected.getJobName(), actual.getJobName());
        assertEquals(expected.getCron(), actual.getCron());
        assertEquals(expected.getTimeZone(), actual.getTimeZone());
        assertEquals(expected.getFixedRateMillis(), actual.getFixedRateMillis());
        assertEquals(expected.getShardingTotalCount(), actual.getShardingTotalCount());
        assertEquals(expected.getShardingItemParameters(), actual.getShardingItemParameters());
        assertEquals(expected.getJobParameter(), actual.getJobParameter());
        assertEquals(expected.isMonitorExecution(), actual.isMonitorExecution());
        assertEquals(expected.isFailover(), actual.isFailover());
        assertEquals(expected.isMisfire(), actual.isMisfire());
        assertEquals(expected.getMaxTimeDiffSeconds(), actual.getMaxTimeDiffSeconds());
        assertEquals(expected.getReconcileIntervalMinutes(), actual.getReconcileIntervalMinutes());
        assertEquals(expected.getJobShardingStrategyType(), actual.getJobShardingStrategyType());
        assertEquals(expected.getJobExecutorThreadPoolSizeProviderType(), actual.getJobExecutorThreadPoolSizeProviderType());
        assertEquals(expected.getJobErrorHandlerType(), actual.getJobErrorHandlerType());
        assertEquals(expected.getJobListenerTypes(), actual.getJobListenerTypes());
        assertEquals(expected.getDescription(), actual.getDescription());
        assertEquals(toMap(expected.getProps()), toMap(actual.getProps()));
        assertEquals(expected.isDisabled(), actual.isDisabled());
        assertEquals(expected.getLabel(), actual.getLabel());
        assertEquals(expected.isStaticSharding(), actual.isStaticSharding());
        assertEquals(expected.getMaxWaitMillis(), actual.getMaxWaitMillis());
        assertEquals(expected.isShutdownAfterLastFire(), actual.isShutdownAfterLastFire());
        assertEquals(expected.getExecutionTimeoutMillis(), actual.getExecutionTimeoutMillis());
        Collection<JobExtraConfiguration> extraConfigs = actual.getExtraConfigurations();
        assertEquals(1, extraConfigs.size());
        JobExtraConfiguration extraConfig = extraConfigs.iterator().next();
        assertInstanceOf(TracingConfiguration.class, extraConfig);
        TracingConfiguration<?> tracingConfig = (TracingConfiguration<?>) extraConfig;
        assertEquals("RDB", tracingConfig.getType());
        Object storage = tracingConfig.getTracingStorageConfiguration().getStorage();
        assertInstanceOf(DataSource.class, storage);
        try (Connection connection = ((DataSource) storage).getConnection()) {
            assertTrue(connection.getMetaData().getURL().startsWith("jdbc:h2:mem:round_trip_"));
        }
    }
    
    private Map<String, String> toMap(final Properties props) {
        Map<String, String> result = new TreeMap<>();
        for (String each : props.stringPropertyNames()) {
            result.put(each, props.getProperty(each));
        }
        return result;
    }
}
