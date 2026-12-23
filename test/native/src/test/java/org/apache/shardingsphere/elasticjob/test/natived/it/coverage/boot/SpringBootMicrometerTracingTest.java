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

package org.apache.shardingsphere.elasticjob.test.natived.it.coverage.boot;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.ExecutionRecorder;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.test.annotation.DirtiesContext;

import java.time.Duration;

/**
 * Verifies in the native image that the Spring Boot Starter measures a job with the Micrometer tracing if a {@code MeterRegistry} bean exists, together with the RDB tracing of {@code application.yml}.
 * The job has properties of the newer job options.
 */
@DirtiesContext
@SpringBootTest(classes = SpringBootMicrometerTracingTest.TestApp.class, properties = {
        "elasticjob.reg-center.type=memory",
        "elasticjob.reg-center.namespace=elasticjob-native-springboot-micrometer",
        "elasticjob.jobs.micrometerBootJob.elasticJobClass=org.apache.shardingsphere.elasticjob.test.natived.commons.audit.boot.MicrometerBootJob",
        "elasticjob.jobs.micrometerBootJob.cron=0/1 * * * * ?",
        "elasticjob.jobs.micrometerBootJob.timeZone=GMT+08:00",
        "elasticjob.jobs.micrometerBootJob.shardingTotalCount=2",
        "elasticjob.jobs.micrometerBootJob.shardingItemParameters=0=a,1=b",
        "elasticjob.jobs.micrometerBootJob.executionTimeoutMillis=30000",
        "elasticjob.jobs.micrometerBootJob.label=alpha"})
@Timeout(180)
class SpringBootMicrometerTracingTest {
    
    private static final String JOB_NAME = "micrometerBootJob";
    
    @Autowired
    private MeterRegistry meterRegistry;
    
    @Test
    void assertJobIsMeasured() {
        ExecutionRecorder.awaitContexts(JOB_NAME, 4);
        Awaitility.await().atMost(Duration.ofSeconds(60)).until(() -> {
            Counter executionCounter = meterRegistry.find("elasticjob.job.executions").tag("job.name", JOB_NAME).counter();
            return null != executionCounter && executionCounter.count() >= 2.0D && null != meterRegistry.find("elasticjob.job.executor.active").tag("job.name", JOB_NAME).gauge();
        });
    }
    
    @SpringBootApplication(scanBasePackages = "org.apache.shardingsphere.elasticjob.test.natived")
    static class TestApp {
        
        @Bean
        public MeterRegistry meterRegistry() {
            return new SimpleMeterRegistry();
        }
    }
}
