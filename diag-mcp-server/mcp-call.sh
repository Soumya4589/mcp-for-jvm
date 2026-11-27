#!/usr/bin/env bash
# Send one stateless MCP 2026-07-28 request with curl (format from the Quarkus MCP Server docs).
#   ./mcp-call.sh tools/list
#   ./mcp-call.sh tools/call get_metric '{"name":"hikaricp.connections.pending"}'
#   ./mcp-call.sh resources/list
#   ./mcp-call.sh resources/read runbook://broken-app
#   ./mcp-call.sh prompts/get diagnose-slow-service '{"symptom":"checkout is slow"}'
#
# Approval (elicitation) retry: the 4th argument is extra JSON put into params, e.g. the
# user's answer and the requestState copied from the input_required result:
#   ./mcp-call.sh tools/call set_log_level '{"logger":"com.zaxxer.hikari","level":"DEBUG"}' \
#     '{"inputResponses":{"approval":{"action":"accept","content":{"approve":true}}},"requestState":"<from first reply>"}'
#
# SHOW=1 ./mcp-call.sh ...   also prints the request body (to stderr).
METHOD="$1"; TOOL="${2:-}"; ARGS="${3:-}"; [ -z "$ARGS" ] && ARGS="{}"
EXTRA="${4:-}"; EXTRA="${EXTRA#\{}"; EXTRA="${EXTRA%\}}"; [ -n "$EXTRA" ] && EXTRA="$EXTRA,"
# This client declares elicitation support, so tools may ask the human (you) for input.
META='"_meta":{"io.modelcontextprotocol/protocolVersion":"2026-07-28","io.modelcontextprotocol/clientInfo":{"name":"curl-client","version":"1.0.0"},"io.modelcontextprotocol/clientCapabilities":{"elicitation":{}}}'
# tools/call and prompts/get name their target in params.name, resources/read in params.uri.
# All three must repeat it in the Mcp-Name header (checked by the server).
if [ "$METHOD" = "tools/call" ] || [ "$METHOD" = "prompts/get" ]; then
  PARAMS="{\"name\":\"$TOOL\",\"arguments\":$ARGS,$EXTRA$META}"
  NAME_HEADER=(-H "Mcp-Name: $TOOL")
elif [ "$METHOD" = "resources/read" ]; then
  PARAMS="{\"uri\":\"$TOOL\",$EXTRA$META}"
  NAME_HEADER=(-H "Mcp-Name: $TOOL")
else
  PARAMS="{$EXTRA$META}"
  NAME_HEADER=()
fi
BODY="{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"$METHOD\",\"params\":$PARAMS}"
[ -n "${SHOW:-}" ] && echo "--> $BODY" >&2
curl --silent --show-error --fail-with-body http://localhost:8081/mcp \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json, text/event-stream' \
  -H 'MCP-Protocol-Version: 2026-07-28' \
  -H "Mcp-Method: $METHOD" \
  "${NAME_HEADER[@]}" \
  --data-binary "$BODY"
echo
