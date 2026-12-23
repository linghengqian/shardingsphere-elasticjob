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

import com.google.common.net.InetAddresses;
import org.apache.shardingsphere.elasticjob.kernel.infra.env.IpUtils;
import org.apache.shardingsphere.elasticjob.kernel.infra.util.SensitiveInfoUtils;
import org.apache.shardingsphere.elasticjob.kernel.infra.yaml.YamlEngine;
import org.apache.shardingsphere.elasticjob.kernel.internal.server.ServerNode;
import org.apache.shardingsphere.elasticjob.kernel.internal.sharding.JobInstance;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the job instance identity in the native image: the local IP and host name, labels, and IPv6 addresses in the YAML of a job instance.
 */
@Timeout(180)
class InstanceIdentityTest {
    
    @Test
    void assertLocalIpAndHostName() {
        assertTrue(InetAddresses.isInetAddress(IpUtils.getIp()));
        assertFalse(IpUtils.getHostName().isEmpty());
    }
    
    @Test
    void assertLocalInstanceLabels() {
        String originalLabels = System.getProperty(JobInstance.INSTANCE_LABELS);
        System.setProperty(JobInstance.INSTANCE_LABELS, "alpha, beta ,,\u7EC4");
        try {
            JobInstance actual = JobInstance.createLocalInstance();
            assertEquals("alpha,beta,\u7EC4", actual.getLabels());
            assertTrue(actual.getJobInstanceId().startsWith(actual.getServerIp() + JobInstance.DELIMITER));
            JobInstance unmarshalled = YamlEngine.unmarshal(YamlEngine.marshal(actual), JobInstance.class);
            assertEquals(actual.getJobInstanceId(), unmarshalled.getJobInstanceId());
            assertEquals("alpha,beta,\u7EC4", unmarshalled.getLabels());
            assertEquals(actual.getServerIp(), unmarshalled.getServerIp());
        } finally {
            if (null == originalLabels) {
                System.clearProperty(JobInstance.INSTANCE_LABELS);
            } else {
                System.setProperty(JobInstance.INSTANCE_LABELS, originalLabels);
            }
        }
    }
    
    @Test
    void assertIpv6JobInstance() {
        JobInstance jobInstance = new JobInstance("2001:db8::1" + JobInstance.DELIMITER + "12345-abcd1234", "x,y", "2001:db8::1");
        String yaml = YamlEngine.marshal(jobInstance);
        JobInstance actual = YamlEngine.unmarshal(yaml, JobInstance.class);
        assertEquals(jobInstance.getJobInstanceId(), actual.getJobInstanceId());
        assertEquals("x,y", actual.getLabels());
        assertEquals("2001:db8::1", actual.getServerIp());
        assertEquals(Optional.of("2001:db8::1"), JobInstance.parseServerIp(actual.getJobInstanceId()));
        assertEquals("2001:db8::1", IpUtils.toCanonicalIp("[2001:DB8:0:0:0:0:0:1]"));
        assertEquals("2001:db8::1", IpUtils.toCanonicalIp("2001:db8::1%eth0"));
        assertTrue(new ServerNode("nativeIpv6Job").isServerPath("/nativeIpv6Job/servers/2001:db8::1"));
        assertFalse(new ServerNode("nativeIpv6Job").isServerPath("/nativeIpv6Job/servers/localhost"));
        assertEquals(Arrays.asList("ip1 is down", "ip2:2181 is down", "ip1: connection refused"),
                SensitiveInfoUtils.filterSensitiveIps(Arrays.asList("2001:db8::1 is down", "192.0.2.7:2181 is down", "2001:db8::1: connection refused")));
        assertNotNull(SensitiveInfoUtils.filterSensitiveIps(Collections.singletonList("no address")));
    }
}
