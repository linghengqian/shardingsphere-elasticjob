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

package org.apache.shardingsphere.elasticjob.test.natived.it.coverage.errorhandler;

import org.apache.shardingsphere.elasticjob.api.JobConfiguration;
import org.apache.shardingsphere.elasticjob.bootstrap.type.ScheduleJobBootstrap;
import org.apache.shardingsphere.elasticjob.kernel.executor.error.handler.JobErrorHandlerFactory;
import org.apache.shardingsphere.elasticjob.reg.base.CoordinatorRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryConfiguration;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryRegistryCenter;
import org.apache.shardingsphere.elasticjob.spi.executor.error.handler.JobErrorHandler;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.FailingSimpleJob;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.FakeSmtpServer;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.time.Duration;
import java.util.Collections;
import java.util.Properties;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the EMAIL error handler against a local SMTP server, which the documentation says is not yet available in the native image.
 * All the tests use the same server, because the handler creates its mail session with <code>Session.getDefaultInstance</code>, which keeps the settings of the first handler.
 */
@Timeout(180)
class EmailErrorHandlerTest {
    
    private static FakeSmtpServer smtpServer;
    
    @BeforeAll
    static void beforeAll() throws IOException {
        smtpServer = new FakeSmtpServer();
    }
    
    @AfterAll
    static void afterAll() throws IOException {
        smtpServer.close();
    }
    
    @Test
    void assertEmailHandler() {
        Properties props = createProps();
        JobErrorHandlerFactory.validateProperties("EMAIL", props);
        JobErrorHandler handler = JobErrorHandlerFactory.newInstance(Collections.singletonList("EMAIL"), props);
        try {
            handler.handleException("nativeEmailJob", new IllegalStateException("native email failure"));
        } finally {
            handler.close();
        }
        assertEquals("native-user:native-password", smtpServer.getCredentials().get(0));
        String message = findMessage("nativeEmailJob");
        assertThat(message, containsString("Subject: native email subject"));
        assertThat(message, containsString("To: audit-to@example.org"));
        assertThat(message, containsString("From: audit-from@example.org"));
        assertThat(message, containsString("text/html"));
        assertTrue(smtpServer.getRecipients().stream().anyMatch(each -> each.contains("audit-to@example.org")), smtpServer.getRecipients().toString());
    }
    
    @Test
    void assertValidatorRejectsMissingProperties() {
        assertThrows(IllegalArgumentException.class, () -> JobErrorHandlerFactory.validateProperties("EMAIL", new Properties()));
    }
    
    @Test
    void assertEmailHandlerOfAJob() {
        String jobName = "nativeEmailHandlerJob";
        CoordinatorRegistryCenter regCenter = new MemoryRegistryCenter(new MemoryConfiguration("elasticjob-test-native-" + jobName));
        regCenter.init();
        Properties props = createProps();
        JobConfiguration.Builder builder = JobConfiguration.newBuilder(jobName, 1).cron("0/1 * * * * ?").jobErrorHandlerType("EMAIL");
        props.stringPropertyNames().forEach(each -> builder.setProperty(each, props.getProperty(each)));
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, new FailingSimpleJob(), builder.build());
        try {
            jobBootstrap.schedule();
            Awaitility.await().atMost(Duration.ofSeconds(60)).until(() -> smtpServer.getMessages().stream().anyMatch(each -> each.contains(jobName)));
        } finally {
            jobBootstrap.shutdown();
            regCenter.close();
        }
    }
    
    private String findMessage(final String jobName) {
        return smtpServer.getMessages().stream().filter(each -> each.contains(jobName)).findFirst()
                .orElseThrow(() -> new AssertionError("The server received no message for " + jobName + ": " + smtpServer.getMessages()));
    }
    
    private Properties createProps() {
        Properties result = new Properties();
        result.setProperty("email.host", "127.0.0.1");
        result.setProperty("email.port", String.valueOf(smtpServer.getPort()));
        result.setProperty("email.useSsl", "false");
        result.setProperty("email.username", "native-user");
        result.setProperty("email.password", "native-password");
        result.setProperty("email.subject", "native email subject");
        result.setProperty("email.from", "audit-from@example.org");
        result.setProperty("email.to", "audit-to@example.org");
        return result;
    }
}
