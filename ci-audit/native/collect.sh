#!/usr/bin/env bash
# Collect the results of a native test run into one directory, to be uploaded as a build artifact.
# Usage: collect.sh <output dir>
set -u
out="${1:?output directory}"
mkdir -p "$out"
t=test/native/target
for d in native-test-reports surefire-reports maven-surefire-plugin-test-ids; do
  if [ -d "$t/$d" ]; then
    mkdir -p "$out/$d"
    cp -r "$t/$d"/. "$out/$d"/
  fi
done
for f in /tmp/native-image-build-output.json "$t"/native-image*.json "$t"/native-image*.txt; do
  [ -f "$f" ] && cp "$f" "$out"/
done
if [ -d "$t" ]; then
  find "$t" -maxdepth 3 -not -path '*/graalvm-reachability-metadata/*' | sort | head -400 > "$out/target-listing.txt"
fi
# the regenerated reachability metadata (generateMetadata profile)
g=reachability-metadata/src/main/resources/META-INF/native-image/org.apache.shardingsphere.elasticjob/generated-reachability-metadata
if [ -d "$g" ]; then
  mkdir -p "$out/generated-reachability-metadata"
  cp -r "$g"/. "$out/generated-reachability-metadata"/
fi
exit 0
