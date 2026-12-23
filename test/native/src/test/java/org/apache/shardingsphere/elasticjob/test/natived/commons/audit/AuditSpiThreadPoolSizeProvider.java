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

import org.apache.shardingsphere.elasticjob.kernel.executor.threadpool.JobExecutorThreadPoolSizeProvider;

/**
 * Job executor thread pool size provider which is registered through SPI, used by the native coverage tests.
 */
public final class AuditSpiThreadPoolSizeProvider implements JobExecutorThreadPoolSizeProvider {
    
    public static final String TYPE = "NATIVE_AUDIT_POOL";
    
    public static final String EVENT_KEY = "native-audit-thread-pool-provider";
    
    @Override
    public int getSize() {
        ExecutionRecorder.addEvent(EVENT_KEY, "size");
        return 2;
    }
    
    @Override
    public String getType() {
        return TYPE;
    }
}
