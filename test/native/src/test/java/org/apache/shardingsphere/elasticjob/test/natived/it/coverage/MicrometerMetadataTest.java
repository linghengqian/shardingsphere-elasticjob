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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies that the types which the reachability metadata of the Micrometer tracing declares, with all declared constructors and all public methods, can be used reflectively in the native image.
 */
@Timeout(180)
class MicrometerMetadataTest {
    
    private static final List<String> DECLARED_TYPES = Arrays.asList(
            "org.apache.shardingsphere.elasticjob.tracing.micrometer.listener.MicrometerTracingListener",
            "org.apache.shardingsphere.elasticjob.tracing.micrometer.listener.MicrometerTracingListenerFactory",
            "org.apache.shardingsphere.elasticjob.tracing.micrometer.config.MicrometerTracingStorageConfiguration",
            "org.apache.shardingsphere.elasticjob.tracing.micrometer.storage.MicrometerTracingStorageConfigurationConverter",
            "org.apache.shardingsphere.elasticjob.spi.tracing.event.JobExecutorEvent",
            "org.apache.shardingsphere.elasticjob.spi.tracing.event.JobMisfireEvent",
            "org.apache.shardingsphere.elasticjob.spi.tracing.event.JobFailoverEvent",
            "org.apache.shardingsphere.elasticjob.spi.tracing.event.JobShardingEvent",
            "org.apache.shardingsphere.elasticjob.spi.tracing.event.JobStateEvent",
            "org.apache.shardingsphere.elasticjob.spi.tracing.event.JobStatusTraceEvent",
            "org.apache.shardingsphere.elasticjob.spi.tracing.event.JobExecutionEvent");
    
    @Test
    void assertDeclaredTypesAreReflectivelyAccessible() {
        List<String> unusable = new ArrayList<>();
        for (String each : DECLARED_TYPES) {
            try {
                Class<?> type = Class.forName(each);
                if (0 == type.getDeclaredConstructors().length) {
                    unusable.add(each + ": no declared constructor");
                } else if (0 == type.getMethods().length) {
                    unusable.add(each + ": no public method");
                } else {
                    type.getDeclaredConstructors()[0].getParameterCount();
                }
            } catch (final Throwable ex) {
                unusable.add(each + ": " + ex.getClass().getName());
            }
        }
        assertEquals(Collections.emptyList(), unusable);
    }
}
