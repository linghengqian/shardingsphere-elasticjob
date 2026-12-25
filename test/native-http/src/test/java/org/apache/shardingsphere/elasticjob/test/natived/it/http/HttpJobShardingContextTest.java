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

package org.apache.shardingsphere.elasticjob.test.natived.it.http;

import com.sun.net.httpserver.HttpServer;
import org.apache.shardingsphere.elasticjob.api.JobConfiguration;
import org.apache.shardingsphere.elasticjob.bootstrap.type.ScheduleJobBootstrap;
import org.apache.shardingsphere.elasticjob.http.props.HttpJobProperties;
import org.apache.shardingsphere.elasticjob.kernel.infra.json.GsonFactory;
import org.apache.shardingsphere.elasticjob.reg.base.CoordinatorRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryConfiguration;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryRegistryCenter;
import org.apache.shardingsphere.elasticjob.spi.executor.item.param.ShardingContext;
import org.apache.shardingsphere.elasticjob.spi.executor.item.type.TypedJobItemExecutor;
import org.apache.shardingsphere.infra.spi.ShardingSphereServiceLoader;
import org.apache.shardingsphere.infra.spi.type.typed.TypedSPILoader;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledInNativeImage;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;

/**
 * Experiment: what does the HTTP job send as its sharding context under GraalVM Native Image?
 */
@EnabledInNativeImage
class HttpJobShardingContextTest {
    
    private static final String JOB_NAME = "nativeHttpShardingContextJob";
    
    private static final List<String> RECEIVED_SHARDING_CONTEXTS = new CopyOnWriteArrayList<>();
    
    private static HttpServer httpServer;
    
    private static CoordinatorRegistryCenter regCenter;
    
    @BeforeAll
    static void beforeAll() throws IOException {
        regCenter = new MemoryRegistryCenter(new MemoryConfiguration("elasticjob-test-native-http"));
        regCenter.init();
        httpServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        httpServer.createContext("/", exchange -> {
            RECEIVED_SHARDING_CONTEXTS.add(String.valueOf(exchange.getRequestHeaders().getFirst(HttpJobProperties.SHARDING_CONTEXT_KEY)));
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        httpServer.start();
    }
    
    @AfterAll
    static void afterAll() {
        httpServer.stop(0);
        regCenter.close();
    }
    
    @Test
    void assertExecutorsInTheImage() {
        List<String> types = new ArrayList<>();
        for (TypedJobItemExecutor each : ShardingSphereServiceLoader.getServiceInstances(TypedJobItemExecutor.class)) {
            types.add(String.valueOf(each.getType()));
        }
        System.out.println("EXPERIMENT typed job item executors in the image: " + types);
    }
    
    @Test
    void assertGsonWritesShardingContext() {
        // A job loads its executor through the SPI, which creates every registered executor, before it serializes a sharding context.
        TypedSPILoader.getService(TypedJobItemExecutor.class, "HTTP");
        String actual = GsonFactory.getGson().toJson(new ShardingContext("nativeHttpJob", "taskId", 3, "jobParameter", 1, "shardingParameter"));
        System.out.println("EXPERIMENT sharding context serialized by Gson in the image: " + actual);
        assertThat(actual, containsString("\"jobName\":\"nativeHttpJob\""));
        assertThat(actual, containsString("\"shardingItem\":1"));
        assertThat(actual, containsString("\"shardingParameter\":\"shardingParameter\""));
    }
    
    @Test
    void assertHttpJobSendsShardingContext() {
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, "HTTP",
                JobConfiguration.newBuilder(JOB_NAME, 3)
                        .setProperty(HttpJobProperties.URI_KEY, "http://127.0.0.1:" + httpServer.getAddress().getPort() + "/" + JOB_NAME)
                        .setProperty(HttpJobProperties.METHOD_KEY, "GET")
                        .cron("0/5 * * * * ?")
                        .shardingItemParameters("0=Norddorf,1=Bordeaux,2=Somerset")
                        .build());
        jobBootstrap.schedule();
        try {
            Awaitility.await().atMost(Duration.ofSeconds(60)).until(() -> !RECEIVED_SHARDING_CONTEXTS.isEmpty());
            System.out.println("EXPERIMENT sharding context header received by the HTTP server: " + RECEIVED_SHARDING_CONTEXTS);
            assertThat(RECEIVED_SHARDING_CONTEXTS.get(0), containsString("\"jobName\":\"" + JOB_NAME + "\""));
            assertThat(RECEIVED_SHARDING_CONTEXTS.get(0), containsString("\"shardingTotalCount\":3"));
        } finally {
            jobBootstrap.shutdown();
        }
    }
}
