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

package org.apache.shardingsphere.elasticjob.test.natived.it.metadata;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledInNativeImage;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Verifies on the JVM that the classes which the reachability metadata of ElasticJob names do exist.
 * An entry of a class which does not exist is silently ignored by GraalVM, and an entry whose condition names a class which does not exist is never applied.
 */
@DisabledInNativeImage
class ReachabilityMetadataConsistencyTest {
    
    private static final String ROOT = "META-INF/native-image/";
    
    private static final List<String> FILES = Arrays.asList(
            "org.apache.shardingsphere.elasticjob/elasticjob-reachability-metadata/reachability-metadata.json",
            "org.apache.shardingsphere.elasticjob/generated-reachability-metadata/reachability-metadata.json",
            "org.apache.zookeeper/zookeeper/3.9.5/reachability-metadata.json",
            "com.alibaba.nacos/nacos-client/3.2.4/reachability-metadata.json",
            "io.grpc/grpc-netty-shaded/1.82.2/reachability-metadata.json",
            "org.springframework/spring-context/6.2.19/reachability-metadata.json",
            "org.springframework.boot/spring-boot/3.5.16/reachability-metadata.json",
            "org.springframework.boot/spring-boot-autoconfigure/3.5.16/reachability-metadata.json");
    
    @Test
    void assertEveryClassOfElasticJobNamedByTheMetadataExists() throws IOException {
        List<String> missing = new ArrayList<>();
        List<String> missingThirdParty = new ArrayList<>();
        for (String each : FILES) {
            for (String[] reference : collectClassReferences(each)) {
                String name = reference[1];
                if (isIntrospectorProbe(name) || exists(name)) {
                    continue;
                }
                (name.startsWith("org.apache.shardingsphere.elasticjob.") ? missing : missingThirdParty).add(each + " " + reference[0] + " " + name);
            }
        }
        missingThirdParty.forEach(each -> System.out.println("THIRD-PARTY-CLASS-NOT-ON-THE-CLASSPATH " + each));
        assertEquals(Collections.emptyList(), missing);
    }
    
    private List<String[]> collectClassReferences(final String file) throws IOException {
        List<String[]> result = new ArrayList<>();
        try (InputStream inputStream = Thread.currentThread().getContextClassLoader().getResourceAsStream(ROOT + file)) {
            assertNotNull(inputStream, file);
            Map<?, ?> metadata = new Yaml().load(inputStream);
            Object reflection = metadata.get("reflection");
            if (!(reflection instanceof List)) {
                return result;
            }
            for (Object each : (List<?>) reflection) {
                Map<?, ?> entry = (Map<?, ?>) each;
                if (entry.get("type") instanceof String) {
                    result.add(new String[]{"type", (String) entry.get("type")});
                }
                Object condition = entry.get("condition");
                if (condition instanceof Map && ((Map<?, ?>) condition).get("typeReached") instanceof String) {
                    result.add(new String[]{"condition.typeReached", (String) ((Map<?, ?>) condition).get("typeReached")});
                }
            }
        }
        return result;
    }
    
    private boolean isIntrospectorProbe(final String name) {
        // java.beans.Introspector looks for <Bean>BeanInfo and <Bean>Customizer, and the agent records the lookups of the classes which do not exist
        for (String each : new String[]{"BeanInfo", "Customizer"}) {
            if (name.endsWith(each) && exists(name.substring(0, name.length() - each.length()))) {
                return true;
            }
        }
        return false;
    }
    
    private boolean exists(final String name) {
        try {
            Class.forName(name, false, Thread.currentThread().getContextClassLoader());
            return true;
        } catch (final ClassNotFoundException | LinkageError ignored) {
            return false;
        }
    }
}
