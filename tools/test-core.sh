#!/usr/bin/env bash
# Verified offline build: compiles core + tests with javac and runs them with the JUnit console launcher.
# Needs: JDK 21, the FAWE jar (FAWE_JAR), guava/fastutil/gson/log4j-api/commons-lang3, junit-platform-console-standalone.
# Bukkit is stubbed at COMPILE time only (tools/stubs); tests run WITHOUT any Bukkit classes on the classpath.
set -euo pipefail
cd "$(dirname "$0")/.."
ROOT=$(pwd)
FAWE_JAR=${FAWE_JAR:-/tmp/deps/fawe.jar}
J=${JUNIT_CONSOLE:-/usr/share/java/junit-platform-console-standalone.jar}
L=${LIBS:-/usr/share/java}
CP=$FAWE_JAR:$L/guava.jar:$L/fastutil.jar:$L/gson.jar:$L/log4j-api.jar:$L/commons-lang3.jar
rm -rf build && mkdir -p build/stubs build/core build/test
javac --release 21 -d build/stubs $(find tools/stubs -name '*.java')
javac -Xlint:all,-path,-deprecation,-removal --release 21 -Werror -d build/core -cp "$CP:build/stubs" $(find schemix-core/src/main -name '*.java')
javac -Xlint:none --release 21 -d build/test -cp "build/core:$CP:build/stubs:$J" $(find schemix-core/src/test -name '*.java')
# FAWE writes a disk cache ("clipboard/") into its working directory, so run from a scratch dir inside build/.
mkdir -p build/run && cd build/run
exec java -jar "$J" execute -cp "$ROOT/build/test:$ROOT/build/core:$CP" --scan-classpath "$ROOT/build/test" --disable-banner --details=${DETAILS:-summary} "$@"
