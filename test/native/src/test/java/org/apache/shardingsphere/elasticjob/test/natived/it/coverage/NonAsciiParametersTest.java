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
import org.apache.shardingsphere.elasticjob.bootstrap.type.ScheduleJobBootstrap;
import org.apache.shardingsphere.elasticjob.kernel.tracing.config.TracingConfiguration;
import org.apache.shardingsphere.elasticjob.reg.base.CoordinatorRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryConfiguration;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.zookeeper.ZookeeperConfiguration;
import org.apache.shardingsphere.elasticjob.reg.zookeeper.ZookeeperRegistryCenter;
import org.apache.shardingsphere.elasticjob.script.props.ScriptJobProperties;
import org.apache.shardingsphere.elasticjob.spi.executor.item.param.ShardingContext;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.ExecutionRecorder;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.FailingSimpleJob;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.RecordingSimpleJob;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies that non-ASCII text in the configuration of a job reaches the job unchanged in the native image.
 */
@Timeout(180)
class NonAsciiParametersTest {
    
    private static final String JOB_PARAMETER = "\u53C2\u6570 \u00FCn\u00EF";
    
    private static final String ITEM_0 = "\u5317\u4EAC";
    
    private static final String ITEM_1 = "Z\u00FCrich";
    
    private static final String ITEM_2 = "\u6771\u4EAC \uD83D\uDE00";
    
    private static final String SHARDING_ITEM_PARAMETERS = "0=" + ITEM_0 + ",1=" + ITEM_1 + ",2=" + ITEM_2;
    
    @Test
    void assertSimpleJobInMemoryRegistryCenter() {
        CoordinatorRegistryCenter regCenter = new MemoryRegistryCenter(new MemoryConfiguration("elasticjob-test-native-non-ascii-memory"));
        regCenter.init();
        try {
            assertSimpleJob(regCenter, "nativeNonAsciiMemoryJob");
        } finally {
            regCenter.close();
        }
    }
    
    @Test
    void assertSimpleJobInZookeeperRegistryCenter() throws Exception {
        try (TestingServer testingServer = new TestingServer()) {
            CoordinatorRegistryCenter regCenter = new ZookeeperRegistryCenter(new ZookeeperConfiguration(testingServer.getConnectString(), "elasticjob-test-native-non-ascii-zookeeper"));
            regCenter.init();
            try {
                assertSimpleJob(regCenter, "nativeNonAsciiZookeeperJob");
            } finally {
                regCenter.close();
            }
        }
    }
    
    @Test
    @EnabledOnOs(OS.LINUX)
    void assertScriptJob() throws IOException {
        CoordinatorRegistryCenter regCenter = new MemoryRegistryCenter(new MemoryConfiguration("elasticjob-test-native-non-ascii-script"));
        regCenter.init();
        Path output = Files.createTempFile("elasticjob-native-script", ".txt");
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, "SCRIPT",
                JobConfiguration.newBuilder("nativeNonAsciiScriptJob", 1)
                        .cron("0/1 * * * * ?")
                        .shardingItemParameters("0=" + ITEM_0)
                        .jobParameter(JOB_PARAMETER)
                        .setProperty(ScriptJobProperties.SCRIPT_KEY, Paths.get("src/test/resources/test-native/sh/record-args.sh").toAbsolutePath() + " " + output)
                        .build());
        try {
            jobBootstrap.schedule();
            Awaitility.await().atMost(Duration.ofSeconds(60)).until(() -> Files.size(output) > 0);
            String actual = new String(Files.readAllBytes(output), StandardCharsets.UTF_8);
            assertThat(actual, containsString(ITEM_0));
            assertThat(actual, containsString(JOB_PARAMETER));
        } finally {
            jobBootstrap.shutdown();
            regCenter.close();
            Files.deleteIfExists(output);
        }
    }
    
    @Test
    void assertFailureCauseIsStoredByRdbTracing() {
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setDriverClassName("org.h2.Driver");
        hikariConfig.setJdbcUrl("jdbc:h2:mem:non_ascii_tracing");
        hikariConfig.setUsername("sa");
        hikariConfig.setPassword("");
        CoordinatorRegistryCenter regCenter = new MemoryRegistryCenter(new MemoryConfiguration("elasticjob-test-native-non-ascii-tracing"));
        regCenter.init();
        String jobName = "nativeNonAsciiTracingJob";
        try (HikariDataSource dataSource = new HikariDataSource(hikariConfig)) {
            ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, new FailingSimpleJob(),
                    JobConfiguration.newBuilder(jobName, 1).cron("0/1 * * * * ?").addExtraConfigurations(new TracingConfiguration<>("RDB", dataSource)).build());
            try {
                jobBootstrap.schedule();
                JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
                Awaitility.await().atMost(Duration.ofSeconds(60)).ignoreExceptions().until(
                        () -> jdbcTemplate.queryForObject("SELECT COUNT(*) FROM JOB_EXECUTION_LOG WHERE job_name = ? AND is_success = 0", Integer.class, jobName) > 0);
                String failureCause = jdbcTemplate.queryForObject("SELECT failure_cause FROM JOB_EXECUTION_LOG WHERE job_name = ? AND is_success = 0 LIMIT 1", String.class, jobName);
                assertThat(failureCause, containsString(FailingSimpleJob.FAILURE_MESSAGE));
            } finally {
                jobBootstrap.shutdown();
                regCenter.close();
            }
        }
    }
    
    private void assertSimpleJob(final CoordinatorRegistryCenter regCenter, final String jobName) {
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, new RecordingSimpleJob(),
                JobConfiguration.newBuilder(jobName, 3).cron("0/1 * * * * ?").shardingItemParameters(SHARDING_ITEM_PARAMETERS).jobParameter(JOB_PARAMETER).build());
        try {
            jobBootstrap.schedule();
            ExecutionRecorder.awaitContexts(jobName, 3);
            for (ShardingContext each : ExecutionRecorder.getContexts(jobName)) {
                assertEquals(JOB_PARAMETER, each.getJobParameter());
                assertEquals(0 == each.getShardingItem() ? ITEM_0 : 1 == each.getShardingItem() ? ITEM_1 : ITEM_2, each.getShardingParameter());
            }
        } finally {
            jobBootstrap.shutdown();
        }
    }
}
