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

import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.apache.shardingsphere.elasticjob.api.JobConfiguration;
import org.apache.shardingsphere.elasticjob.bootstrap.type.ScheduleJobBootstrap;
import org.apache.shardingsphere.elasticjob.http.props.HttpJobProperties;
import org.apache.shardingsphere.elasticjob.kernel.executor.error.handler.JobErrorHandlerFactory;
import org.apache.shardingsphere.elasticjob.reg.base.CoordinatorRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryConfiguration;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryRegistryCenter;
import org.apache.shardingsphere.elasticjob.spi.executor.error.handler.JobErrorHandler;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.AuditSpiElasticJobListener;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.AuditSpiJobErrorHandler;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.ExecutionRecorder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Verifies HTTPS requests with the default trust store in the native image: the HTTP client of the DINGTALK and WECHAT error handlers, the handlers themselves, and an HTTP job.
 * The webhooks of DingTalk and WeCom are HTTPS URLs. The tests send their requests to https://example.com/, which IANA reserves for examples in documents.
 */
@Timeout(300)
class HttpsDefaultTrustStoreTest {
    
    private static final String HTTPS_URI = "https://example.com/";
    
    @Test
    void assertHttpClientOfTheErrorHandlers() {
        IOException last = null;
        for (int i = 0; i < 3; i++) {
            try (CloseableHttpClient httpClient = HttpClients.createDefault(); CloseableHttpResponse response = httpClient.execute(new HttpGet(HTTPS_URI))) {
                assertEquals(200, response.getStatusLine().getStatusCode());
                return;
            } catch (final IOException ex) {
                last = ex;
            }
        }
        fail("The HTTP client of the error handlers cannot request " + HTTPS_URI, last);
    }
    
    @Test
    void assertDingtalkAndWechatHandlers() {
        for (String each : Arrays.asList("DINGTALK", "WECHAT")) {
            Properties props = new Properties();
            props.setProperty(each.toLowerCase() + ".webhook", HTTPS_URI);
            JobErrorHandler handler = JobErrorHandlerFactory.newInstance(Collections.singletonList(each), props);
            // The handler adds the IOException of a failed request to the suppressed exceptions of the cause, and logs it.
            IllegalStateException cause = new IllegalStateException("https probe of " + each);
            try {
                handler.handleException("nativeHttps" + each + "Job", cause);
            } finally {
                handler.close();
            }
            assertEquals(0, cause.getSuppressed().length, Arrays.toString(cause.getSuppressed()));
        }
    }
    
    @Test
    void assertHttpJob() {
        String jobName = "nativeHttpsJob";
        CoordinatorRegistryCenter regCenter = new MemoryRegistryCenter(new MemoryConfiguration("elasticjob-test-native-https"));
        regCenter.init();
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, "HTTP",
                JobConfiguration.newBuilder(jobName, 1).cron("0/1 * * * * ?").jobListenerTypes(AuditSpiElasticJobListener.TYPE).jobErrorHandlerType(AuditSpiJobErrorHandler.TYPE)
                        .setProperty(HttpJobProperties.URI_KEY, HTTPS_URI).setProperty(HttpJobProperties.METHOD_KEY, "GET").build());
        try {
            jobBootstrap.schedule();
            ExecutionRecorder.awaitEvent(jobName, "listener-after");
            List<String> events = ExecutionRecorder.getEvents(jobName);
            assertTrue(events.stream().noneMatch(each -> each.startsWith("error:")), events.toString());
        } finally {
            jobBootstrap.shutdown();
            regCenter.close();
        }
    }
}
