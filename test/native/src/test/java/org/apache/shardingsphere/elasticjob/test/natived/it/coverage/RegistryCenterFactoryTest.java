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

import org.apache.curator.test.TestingServer;
import org.apache.shardingsphere.elasticjob.lifecycle.internal.reg.RegistryCenterFactory;
import org.apache.shardingsphere.elasticjob.reg.base.CoordinatorRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.memory.MemoryRegistryCenter;
import org.apache.shardingsphere.elasticjob.reg.zookeeper.ZookeeperRegistryCenter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Verifies that the lifecycle module finds the {@code RegistryCenterCreator} of each registry center provider through SPI in the native image.
 */
@Timeout(180)
class RegistryCenterFactoryTest {
    
    @Test
    void assertCreateZookeeperRegistryCenter() throws Exception {
        try (TestingServer testingServer = new TestingServer()) {
            CoordinatorRegistryCenter actual = RegistryCenterFactory.createCoordinatorRegistryCenter(testingServer.getConnectString(), "elasticjob-test-native-factory-zookeeper", null);
            assertInstanceOf(ZookeeperRegistryCenter.class, actual);
            actual.persist("/factory", "zookeeper");
            assertEquals("zookeeper", actual.get("/factory"));
            assertSame(actual, RegistryCenterFactory.createCoordinatorRegistryCenter(testingServer.getConnectString(), "elasticjob-test-native-factory-zookeeper", null));
            actual.close();
        }
    }
    
    @Test
    void assertCreateMemoryRegistryCenter() {
        CoordinatorRegistryCenter actual = RegistryCenterFactory.createCoordinatorRegistryCenter("memory://native-factory", "elasticjob-test-native-factory-memory", null);
        assertInstanceOf(MemoryRegistryCenter.class, actual);
        actual.persist("/factory", "memory");
        assertEquals("memory", actual.get("/factory"));
        actual.close();
    }
}
