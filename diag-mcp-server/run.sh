#!/usr/bin/env bash
# Build the MCP server and start it on http://localhost:8081/mcp
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 21)}"
./gradlew -q quarkusBuild
exec "$JAVA_HOME/bin/java" -jar build/quarkus-app/quarkus-run.jar
