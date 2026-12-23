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
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.shardingsphere.elasticjob.api.JobConfiguration;
import org.apache.shardingsphere.elasticjob.api.JobExtraConfiguration;
import org.apache.shardingsphere.elasticjob.bootstrap.type.ScheduleJobBootstrap;
import org.apache.shardingsphere.elasticjob.kernel.internal.config.JobConfigurationPOJO;
import org.apache.shardingsphere.elasticjob.kernel.tracing.config.TracingConfiguration;
import org.apache.shardingsphere.elasticjob.lifecycle.internal.settings.JobConfigurationAPIImpl;
import org.apache.shardingsphere.elasticjob.reg.base.CoordinatorRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryConfiguration;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryRegistryCenter;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.ExecutionRecorder;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.RecordingSimpleJob;
import org.apache.shardingsphere.elasticjob.tracing.micrometer.config.MicrometerTracingStorageConfiguration;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.util.Collection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies in the native image that a running job, not events which a test posts by itself, is measured by the Micrometer tracing, alone and together with the RDB tracing.
 */
@Timeout(180)
class MicrometerJobMetricsTest {
    
    @Test
    void assertMetricsOfRunningJob() {
        String jobName = "nativeMicrometerJob";
        MeterRegistry meterRegistry = new SimpleMeterRegistry();
        CoordinatorRegistryCenter regCenter = new MemoryRegistryCenter(new MemoryConfiguration("elasticjob-test-native-micrometer"));
        regCenter.init();
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, new RecordingSimpleJob(),
                JobConfiguration.newBuilder(jobName, 2).cron("0/1 * * * * ?").shardingItemParameters("0=a,1=b")
                        .addExtraConfigurations(TracingConfiguration.fromStorageConfiguration("MICROMETER", new MicrometerTracingStorageConfiguration(meterRegistry))).build());
        try {
            jobBootstrap.schedule();
            ExecutionRecorder.awaitContexts(jobName, 4);
            Awaitility.await().atMost(Duration.ofSeconds(60)).until(() -> {
                Counter executionCounter = meterRegistry.find("elasticjob.job.executions").tag("job.name", jobName).counter();
                return null != executionCounter && executionCounter.count() >= 2.0D
                        && null != meterRegistry.find("elasticjob.job.executor.active").tag("job.name", jobName).gauge();
            });
        } finally {
            jobBootstrap.shutdown();
            regCenter.close();
        }
    }
    
    @Test
    void assertMetricsAndRdbTracingOfRunningJob() {
        String jobName = "nativeMicrometerAndRdbJob";
        MeterRegistry meterRegistry = new SimpleMeterRegistry();
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setDriverClassName("org.h2.Driver");
        hikariConfig.setJdbcUrl("jdbc:h2:mem:micrometer_and_rdb");
        hikariConfig.setUsername("sa");
        hikariConfig.setPassword("");
        CoordinatorRegistryCenter regCenter = new MemoryRegistryCenter(new MemoryConfiguration("elasticjob-test-native-micrometer-rdb"));
        regCenter.init();
        try (HikariDataSource dataSource = new HikariDataSource(hikariConfig)) {
            ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, new RecordingSimpleJob(),
                    JobConfiguration.newBuilder(jobName, 2).cron("0/1 * * * * ?").shardingItemParameters("0=a,1=b")
                            .addExtraConfigurations(new TracingConfiguration<>("RDB", dataSource))
                            .addExtraConfigurations(TracingConfiguration.fromStorageConfiguration("MICROMETER", new MicrometerTracingStorageConfiguration(meterRegistry))).build());
            try {
                jobBootstrap.schedule();
                JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
                Awaitility.await().atMost(Duration.ofSeconds(60)).ignoreExceptions().until(() -> {
                    Counter executionCounter = meterRegistry.find("elasticjob.job.executions").tag("job.name", jobName).counter();
                    Integer rows = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM JOB_EXECUTION_LOG WHERE job_name = ? AND is_success = 1", Integer.class, jobName);
                    return null != executionCounter && executionCounter.count() >= 2.0D && null != rows && rows >= 2;
                });
                JobConfigurationPOJO pojo = new JobConfigurationAPIImpl(regCenter).getJobConfiguration(jobName);
                assertNotNull(pojo);
                Collection<JobExtraConfiguration> extraConfigs = pojo.toJobConfiguration().getExtraConfigurations();
                assertEquals(1, extraConfigs.size());
                assertTrue(extraConfigs.stream().allMatch(each -> each instanceof TracingConfiguration && "RDB".equals(((TracingConfiguration<?>) each).getType())));
            } finally {
                jobBootstrap.shutdown();
            }
        } finally {
            regCenter.close();
        }
    }
}
