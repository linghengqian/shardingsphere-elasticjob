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

package org.apache.shardingsphere.elasticjob.test.natived.it.errorhandler;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import org.apache.shardingsphere.elasticjob.api.JobConfiguration;
import org.apache.shardingsphere.elasticjob.bootstrap.type.ScheduleJobBootstrap;
import org.apache.shardingsphere.elasticjob.kernel.executor.error.handler.JobErrorHandlerFactory;
import org.apache.shardingsphere.elasticjob.reg.base.CoordinatorRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryConfiguration;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryRegistryCenter;
import org.apache.shardingsphere.elasticjob.simple.job.SimpleJob;
import org.apache.shardingsphere.elasticjob.spi.executor.error.handler.JobErrorHandler;
import org.apache.shardingsphere.elasticjob.spi.executor.item.param.ShardingContext;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Verifies the DINGTALK and WECHAT error handlers against a local HTTP server, which the documentation says are not yet available in the native image.
 */
@Timeout(180)
class WebhookErrorHandlerTest {
    
    private static final String FAILURE_MESSAGE = "failure of the native test \u5931\u8D25 \u00FCn\u00EF";
    
    private static final List<String> REQUESTS = new CopyOnWriteArrayList<>();
    
    private static HttpServer httpServer;
    
    @BeforeAll
    static void beforeAll() throws IOException {
        httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        httpServer.createContext("/", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            REQUESTS.add(exchange.getRequestMethod() + " " + exchange.getRequestURI() + "\n" + new String(body, StandardCharsets.UTF_8));
            byte[] response = "{\"errcode\":0,\"errmsg\":\"ok\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        httpServer.start();
    }
    
    @AfterAll
    static void afterAll() {
        httpServer.stop(0);
    }
    
    @Test
    void assertDingtalkHandlerWithSecretAndKeyword() {
        Properties props = new Properties();
        props.setProperty("dingtalk.webhook", url("/dingtalk/robot/send?access_token=native-token"));
        props.setProperty("dingtalk.keyword", "[native-test] ");
        props.setProperty("dingtalk.secret", "native-secret");
        JobErrorHandlerFactory.validateProperties("DINGTALK", props);
        String request = handle("DINGTALK", props, "nativeDingtalkJob");
        assertThat(request, startsWith("POST /dingtalk/robot/send?access_token=native-token&timestamp="));
        assertThat(request.substring(0, request.indexOf('\n')), containsString("&sign="));
        JsonObject body = parseBody(request);
        assertEquals("text", body.get("msgtype").getAsString());
        String content = body.getAsJsonObject("text").get("content").getAsString();
        assertThat(content, startsWith("[native-test] Job 'nativeDingtalkJob' exception occur in job processing"));
        assertThat(content, containsString(FAILURE_MESSAGE));
    }
    
    @Test
    void assertDingtalkHandlerWithoutSecret() {
        Properties props = new Properties();
        props.setProperty("dingtalk.webhook", url("/dingtalk-plain/robot/send?access_token=native-token"));
        String request = handle("DINGTALK", props, "nativeDingtalkPlainJob");
        assertEquals("POST /dingtalk-plain/robot/send?access_token=native-token", request.substring(0, request.indexOf('\n')));
        assertThat(parseBody(request).getAsJsonObject("text").get("content").getAsString(), startsWith("Job 'nativeDingtalkPlainJob' exception occur in job processing"));
    }
    
    @Test
    void assertWechatHandler() {
        Properties props = new Properties();
        props.setProperty("wechat.webhook", url("/wechat/cgi-bin/webhook/send?key=native-key"));
        props.setProperty("wechat.connectTimeoutMilliseconds", "2000");
        props.setProperty("wechat.readTimeoutMilliseconds", "4000");
        JobErrorHandlerFactory.validateProperties("WECHAT", props);
        String request = handle("WECHAT", props, "nativeWechatJob");
        assertEquals("POST /wechat/cgi-bin/webhook/send?key=native-key", request.substring(0, request.indexOf('\n')));
        JsonObject body = parseBody(request);
        assertEquals("text", body.get("msgtype").getAsString());
        String content = body.getAsJsonObject("text").get("content").getAsString();
        assertThat(content, startsWith("Job 'nativeWechatJob' exception occur in job processing"));
        assertThat(content, containsString(FAILURE_MESSAGE));
    }
    
    @Test
    void assertValidatorsRejectMissingProperties() {
        assertThrows(IllegalArgumentException.class, () -> JobErrorHandlerFactory.validateProperties("DINGTALK", new Properties()));
        assertThrows(IllegalArgumentException.class, () -> JobErrorHandlerFactory.validateProperties("WECHAT", new Properties()));
    }
    
    @Test
    void assertHandlersDoNotThrowWhenTheWebhookIsUnreachable() {
        Properties props = new Properties();
        props.setProperty("wechat.webhook", "http://127.0.0.1:1/unreachable");
        props.setProperty("wechat.connectTimeoutMilliseconds", "1000");
        JobErrorHandler handler = JobErrorHandlerFactory.newInstance(Collections.singletonList("WECHAT"), props);
        try {
            assertDoesNotThrow(() -> handler.handleException("nativeUnreachableJob", new IllegalStateException("unreachable")));
        } finally {
            handler.close();
        }
    }
    
    @Test
    void assertDingtalkHandlerOfAJob() {
        String jobName = "nativeDingtalkHandlerJob";
        CoordinatorRegistryCenter regCenter = new MemoryRegistryCenter(new MemoryConfiguration("elasticjob-test-native-" + jobName));
        regCenter.init();
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, new FailingJob(),
                JobConfiguration.newBuilder(jobName, 1).cron("0/1 * * * * ?").jobErrorHandlerType("DINGTALK")
                        .setProperty("dingtalk.webhook", url("/job/dingtalk/robot/send?access_token=job-token")).build());
        try {
            jobBootstrap.schedule();
            Awaitility.await().atMost(Duration.ofSeconds(60)).until(() -> REQUESTS.stream().anyMatch(each -> each.contains("/job/dingtalk/") && each.contains(jobName)));
        } finally {
            jobBootstrap.shutdown();
            regCenter.close();
        }
    }
    
    private String handle(final String type, final Properties props, final String jobName) {
        JobErrorHandler handler = JobErrorHandlerFactory.newInstance(Collections.singletonList(type), props);
        try {
            handler.handleException(jobName, new IllegalStateException(FAILURE_MESSAGE));
        } finally {
            handler.close();
        }
        return REQUESTS.stream().filter(each -> each.contains(jobName)).findFirst().orElseThrow(() -> new AssertionError("The server received no request for " + jobName + ": " + REQUESTS));
    }
    
    private JsonObject parseBody(final String request) {
        return JsonParser.parseString(request.substring(request.indexOf('\n') + 1)).getAsJsonObject();
    }
    
    private String url(final String pathAndQuery) {
        return "http://127.0.0.1:" + httpServer.getAddress().getPort() + pathAndQuery;
    }
    
    private static final class FailingJob implements SimpleJob {
        
        @Override
        public void execute(final ShardingContext shardingContext) {
            throw new IllegalStateException(FAILURE_MESSAGE);
        }
    }
}
