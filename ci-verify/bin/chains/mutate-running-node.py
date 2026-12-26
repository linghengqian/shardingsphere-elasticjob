import sys
root = sys.argv[1]
def sub(path, old, new):
    p = root + "/" + path
    s = open(p, encoding="utf-8").read()
    assert s.count(old) == 1, (path, s.count(old))
    open(p, "w", encoding="utf-8").write(s.replace(old, new))
# (a1) a running node which an earlier execution left behind is written over in place instead of being removed and created again
sub("kernel/src/main/java/org/apache/shardingsphere/elasticjob/kernel/internal/sharding/ExecutionService.java",
    "        if (ephemeral && null != current) {", "        if (false && ephemeral && null != current) {")
# (a2) the memory registry center marks a key which exists as ephemeral when it is written over
sub("registry-center/provider/memory/src/main/java/org/apache/shardingsphere/elasticjob/reg/memory/MemoryRegistryCenter.java",
    "        if (ephemeral && null == expectedValue) {", "        if (ephemeral) {")
# (a3) the nacos registry center stops tracking a key whose removal did not happen
sub("registry-center/provider/nacos/src/main/java/org/apache/shardingsphere/elasticjob/reg/nacos/NacosRegistryCenter.java",
    "        if (matched.get()) {\n            ephemeralKeys.remove(normalized);\n        }\n        return matched.get();",
    "        ephemeralKeys.remove(normalized);\n        return matched.get();")
print("mutated")
