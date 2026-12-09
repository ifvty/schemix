#!/usr/bin/env bash
# Builds the three jars with plain javac/jar (no Maven needed). Run tools/test-core.sh first.
# NOTE: schemix-bukkit and the example are compiled against minimal Bukkit STUBS (tools/stubs), not the real Paper API.
set -euo pipefail
cd "$(dirname "$0")/.."
FAWE_JAR=${FAWE_JAR:-/tmp/deps/fawe.jar}; L=${LIBS:-/usr/share/java}
CP=$FAWE_JAR:$L/guava.jar:$L/fastutil.jar:$L/gson.jar:$L/log4j-api.jar:$L/commons-lang3.jar
V=1.0.0
rm -rf build dist && mkdir -p build/stubs build/core build/bukkit build/example dist
javac --release 21 -d build/stubs $(find tools/stubs -name '*.java')
javac --release 21 -Xlint:all,-path,-deprecation,-removal -Werror -d build/core -cp "$CP:build/stubs" $(find schemix-core/src/main -name '*.java')
javac --release 21 -Xlint:all,-path -Werror -d build/bukkit -cp "build/core:$CP:build/stubs" $(find schemix-bukkit/src/main -name '*.java')
javac --release 21 -Xlint:all,-path -Werror -d build/example -cp "build/bukkit:build/core:$CP:build/stubs" $(find schemix-example/src/main -name '*.java')
jar --create --file dist/schemix-core-$V.jar -C build/core . LICENSE 2>/dev/null || jar --create --file dist/schemix-core-$V.jar -C build/core .
jar --create --file dist/schemix-bukkit-$V.jar -C build/bukkit .
mkdir -p build/fat && cp -r build/core/* build/bukkit/* build/example/* build/fat/ && cp schemix-example/src/main/resources/plugin.yml build/fat/
jar --create --file dist/SchemixExample-$V.jar -C build/fat .
ls -l dist
