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

import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.CuratorFrameworkFactory;
import org.apache.curator.retry.RetryOneTime;
import org.apache.curator.test.TestingServer;
import org.apache.shardingsphere.elasticjob.api.JobConfiguration;
import org.apache.shardingsphere.elasticjob.bootstrap.type.ScheduleJobBootstrap;
import org.apache.shardingsphere.elasticjob.reg.base.CoordinatorRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.exception.RegException;
import org.apache.shardingsphere.elasticjob.reg.zookeeper.ZookeeperConfiguration;
import org.apache.shardingsphere.elasticjob.reg.zookeeper.ZookeeperRegistryCenter;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.ExecutionRecorder;
import org.apache.shardingsphere.elasticjob.test.natived.commons.audit.RecordingSimpleJob;
import org.apache.zookeeper.KeeperException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the digest ACL of {@code ZookeeperRegistryCenter} in the native image: nodes are only readable with the digest.
 */
@Timeout(180)
class ZookeeperDigestTest {
    
    private static final String NAMESPACE = "elasticjob-test-native-digest";
    
    private static final String DIGEST = "elasticjob:secret";
    
    @Test
    void assertDigestProtectsNodesAndJobRuns() throws Exception {
        try (TestingServer testingServer = new TestingServer()) {
            ZookeeperConfiguration digestConfig = new ZookeeperConfiguration(testingServer.getConnectString(), NAMESPACE);
            digestConfig.setDigest(DIGEST);
            CoordinatorRegistryCenter digestRegCenter = new ZookeeperRegistryCenter(digestConfig);
            digestRegCenter.init();
            try {
                digestRegCenter.persist("/secured/key", "value");
                digestRegCenter.persistEphemeral("/secured/ephemeral", "temporary");
                assertEquals("value", digestRegCenter.getDirectly("/secured/key"));
                assertAnonymousClientIsRejected(testingServer.getConnectString());
                assertWrongDigestIsRejected(testingServer.getConnectString());
                assertEquals("value", createRegCenter(testingServer.getConnectString(), DIGEST).getDirectly("/secured/key"));
                assertJobRuns(digestRegCenter);
            } finally {
                digestRegCenter.close();
            }
        }
    }
    
    private void assertAnonymousClientIsRejected(final String connectString) throws Exception {
        try (CuratorFramework client = CuratorFrameworkFactory.newClient(connectString, new RetryOneTime(100))) {
            client.start();
            assertTrue(client.blockUntilConnected(30, TimeUnit.SECONDS));
            assertThrows(KeeperException.NoAuthException.class, () -> client.getData().forPath("/" + NAMESPACE + "/secured/key"));
        }
        try (CuratorFramework client = CuratorFrameworkFactory.builder().connectString(connectString).retryPolicy(new RetryOneTime(100))
                .authorization("digest", "elasticjob:wrong".getBytes(StandardCharsets.UTF_8)).build()) {
            client.start();
            assertTrue(client.blockUntilConnected(30, TimeUnit.SECONDS));
            assertThrows(KeeperException.NoAuthException.class, () -> client.getData().forPath("/" + NAMESPACE + "/secured/key"));
        }
    }
    
    private void assertWrongDigestIsRejected(final String connectString) {
        CoordinatorRegistryCenter wrongRegCenter = createRegCenter(connectString, "elasticjob:wrong");
        try {
            assertThrows(RegException.class, () -> wrongRegCenter.getDirectly("/secured/key"));
        } finally {
            wrongRegCenter.close();
        }
    }
    
    private CoordinatorRegistryCenter createRegCenter(final String connectString, final String digest) {
        ZookeeperConfiguration config = new ZookeeperConfiguration(connectString, NAMESPACE);
        config.setDigest(digest);
        CoordinatorRegistryCenter result = new ZookeeperRegistryCenter(config);
        result.init();
        return result;
    }
    
    private void assertJobRuns(final CoordinatorRegistryCenter regCenter) {
        String jobName = "nativeDigestJob";
        ScheduleJobBootstrap jobBootstrap = new ScheduleJobBootstrap(regCenter, new RecordingSimpleJob(),
                JobConfiguration.newBuilder(jobName, 2).cron("0/1 * * * * ?").shardingItemParameters("0=a,1=b").build());
        try {
            jobBootstrap.schedule();
            ExecutionRecorder.awaitContexts(jobName, 2);
        } finally {
            jobBootstrap.shutdown();
        }
    }
}
