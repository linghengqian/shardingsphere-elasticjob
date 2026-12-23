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

package org.apache.shardingsphere.elasticjob.test.natived.commons.audit;

import org.apache.shardingsphere.elasticjob.spi.executor.item.param.ShardingContext;
import org.awaitility.Awaitility;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Recorder of what the jobs and the SPI implementations did in the native coverage tests, keyed by job name.
 */
public final class ExecutionRecorder {
    
    private static final Map<String, List<ShardingContext>> CONTEXTS = new ConcurrentHashMap<>();
    
    private static final Map<String, List<String>> EVENTS = new ConcurrentHashMap<>();
    
    private ExecutionRecorder() {
    }
    
    /**
     * Record the sharding context of an execution.
     *
     * @param shardingContext sharding context
     */
    public static void record(final ShardingContext shardingContext) {
        CONTEXTS.computeIfAbsent(shardingContext.getJobName(), key -> new CopyOnWriteArrayList<>()).add(shardingContext);
    }
    
    /**
     * Get the recorded sharding contexts of a job.
     *
     * @param jobName job name
     * @return sharding contexts
     */
    public static List<ShardingContext> getContexts(final String jobName) {
        return CONTEXTS.getOrDefault(jobName, Collections.emptyList());
    }
    
    /**
     * Wait until a job has been executed for at least the given number of sharding items.
     *
     * @param jobName job name
     * @param count number of executed sharding items
     */
    public static void awaitContexts(final String jobName, final int count) {
        Awaitility.await().atMost(Duration.ofSeconds(60)).until(() -> getContexts(jobName).size() >= count);
    }
    
    /**
     * Add an event.
     *
     * @param key key of the event, usually a job name
     * @param event event
     */
    public static void addEvent(final String key, final String event) {
        EVENTS.computeIfAbsent(key, each -> new CopyOnWriteArrayList<>()).add(event);
    }
    
    /**
     * Get the events of a key.
     *
     * @param key key of the events
     * @return events
     */
    public static List<String> getEvents(final String key) {
        return EVENTS.getOrDefault(key, Collections.emptyList());
    }
    
    /**
     * Wait until an event which starts with the prefix is recorded.
     *
     * @param key key of the events
     * @param prefix prefix of the event
     */
    public static void awaitEvent(final String key, final String prefix) {
        Awaitility.await().atMost(Duration.ofSeconds(60)).until(() -> getEvents(key).stream().anyMatch(each -> each.startsWith(prefix)));
    }
    
    /**
     * Count the events of a key which start with the prefix.
     *
     * @param key key of the events
     * @param prefix prefix of the events
     * @return number of events
     */
    public static long countEvents(final String key, final String prefix) {
        return getEvents(key).stream().filter(each -> each.startsWith(prefix)).count();
    }
}
