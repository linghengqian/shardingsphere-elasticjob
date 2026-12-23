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

import org.apache.shardingsphere.elasticjob.spi.executor.error.handler.JobErrorHandler;

/**
 * Job error handler which is registered through SPI, used by the native coverage tests.
 */
public final class AuditSpiJobErrorHandler implements JobErrorHandler {
    
    public static final String TYPE = "NATIVE_AUDIT_ERROR_HANDLER";
    
    @Override
    public void handleException(final String jobName, final Throwable cause) {
        ExecutionRecorder.addEvent(jobName, "error:" + cause.getMessage());
    }
    
    @Override
    public String getType() {
        return TYPE;
    }
}
