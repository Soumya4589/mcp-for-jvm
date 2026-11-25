#!/usr/bin/env bash
# Send one stateless MCP 2026-07-28 request with curl (format from the Quarkus MCP Server docs).
#   ./mcp-call.sh tools/list
#   ./mcp-call.sh tools/call get_metric '{"name":"hikaricp.connections.pending"}'
METHOD="$1"; TOOL="${2:-}"; ARGS="${3:-}"; [ -z "$ARGS" ] && ARGS="{}"
META='"_meta":{"io.modelcontextprotocol/protocolVersion":"2026-07-28","io.modelcontextprotocol/clientInfo":{"name":"curl-client","version":"1.0.0"},"io.modelcontextprotocol/clientCapabilities":{}}'
if [ "$METHOD" = "tools/call" ]; then
  PARAMS="{\"name\":\"$TOOL\",\"arguments\":$ARGS,$META}"
  NAME_HEADER=(-H "Mcp-Name: $TOOL")
else
  PARAMS="{$META}"
  NAME_HEADER=()
fi
curl --silent --show-error --fail-with-body http://localhost:8081/mcp \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -H 'MCP-Protocol-Version: 2026-07-28' \
  -H "Mcp-Method: $METHOD" \
  "${NAME_HEADER[@]}" \
  --data-binary "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"$METHOD\",\"params\":$PARAMS}"
echo
