#!/usr/bin/env bash
# Build broken-app and start it on port 8080 with a 256 MB heap (needed for Fault B).
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 21)}"
./gradlew -q bootJar
exec "$JAVA_HOME/bin/java" -Xmx256m -jar build/libs/broken-app-0.0.1-SNAPSHOT.jar
