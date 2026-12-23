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

import com.sun.net.httpserver.HttpServer;
import org.apache.shardingsphere.elasticjob.api.JobConfiguration;
import org.apache.shardingsphere.elasticjob.bootstrap.type.ScheduleJobBootstrap;
import org.apache.shardingsphere.elasticjob.http.props.HttpJobProperties;
import org.apache.shardingsphere.elasticjob.reg.base.CoordinatorRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryConfiguration;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryRegistryCenter;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;

/**
 * Verifies the request of HTTP jobs with a body in the native image: the method, the content type, the body, and the sharding context serialized by Gson into a header.
 */
@Timeout(180)
class HttpJobMethodTest {
    
    private static final Map<String, String> REQUESTS = new ConcurrentHashMap<>();
    
    private static HttpServer httpServer;
    
    @BeforeAll
    static void beforeAll() throws IOException {
        httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        httpServer.createContext("/", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            REQUESTS.put(exchange.getRequestURI().getPath(), exchange.getRequestMethod() + "|" + exchange.getRequestHeaders().getFirst("Content-Type") + "|"
                    + new String(body, StandardCharsets.UTF_8) + "|" + exchange.getRequestHeaders().getFirst(HttpJobProperties.SHARDING_CONTEXT_KEY));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        httpServer.start();
    }
    
    @AfterAll
    static void afterAll() {
        httpServer.stop(0);
    }
    
    @Test
    void assertPost() {
        assertRequest("nativeHttpPostJob", "POST");
    }
    
    @Test
    void assertPut() {
        assertRequest("nativeHttpPutJob", "PUT");
    }
    
    private void assertRequest(final String jobName, final String method) {
        CoordinatorRegistryCenter regCenter = new MemoryRegistryCenter(new MemoryConfiguration("elasticjob-test-native-http-" + method.toLowerCase()));
        regCenter.init();
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, "HTTP",
                JobConfiguration.newBuilder(jobName, 1)
                        .cron("0/1 * * * * ?")
                        .shardingItemParameters("0=item")
                        .jobParameter("parameter")
                        .setProperty(HttpJobProperties.URI_KEY, "http://127.0.0.1:" + httpServer.getAddress().getPort() + "/" + jobName)
                        .setProperty(HttpJobProperties.METHOD_KEY, method)
                        .setProperty(HttpJobProperties.DATA_KEY, "{\"key\":\"value\"}")
                        .setProperty(HttpJobProperties.CONTENT_TYPE_KEY, "application/json")
                        .build());
        try {
            jobBootstrap.schedule();
            Awaitility.await().atMost(Duration.ofSeconds(60)).until(() -> REQUESTS.containsKey("/" + jobName));
            String[] actual = REQUESTS.get("/" + jobName).split("\\|", 4);
            assertThat(actual[0], is(method));
            assertThat(actual[1], is("application/json"));
            assertThat(actual[2], is("{\"key\":\"value\"}"));
            assertThat(actual[3], containsString("\"jobName\":\"" + jobName + "\""));
            assertThat(actual[3], containsString("\"shardingParameter\":\"item\""));
            assertThat(actual[3], containsString("\"jobParameter\":\"parameter\""));
        } finally {
            jobBootstrap.shutdown();
            regCenter.close();
        }
    }
}
