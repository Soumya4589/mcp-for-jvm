#!/usr/bin/env bash
# Shows the full set_log_level approval exchange from curl (stateless MCP 2026-07-28, MRTR):
#   request 1 -> input_required (the question)  -> request 2 with your answer -> result
#   ./approval-demo.sh com.zaxxer.hikari DEBUG accept     (or: decline, cancel)
cd "$(dirname "$0")"
LOGGER="${1:-com.zaxxer.hikari}"; LEVEL="${2:-DEBUG}"; ACTION="${3:-accept}"
ARGS="{\"logger\":\"$LOGGER\",\"level\":\"$LEVEL\"}"
pp() { python3 -c 'import json,sys; print(json.dumps(json.loads(sys.stdin.read()), indent=2))'; }
show() { # $1 title; runs mcp-call.sh once, prints request and response
  local title="$1"; shift
  local req; req=$(mktemp)
  RESPONSE=$(SHOW=1 ./mcp-call.sh "$@" 2>"$req")
  echo "########## REQUEST $title"; sed 's/^--> //' "$req" | pp
  echo "########## RESPONSE $title"; echo "$RESPONSE" | pp
  rm -f "$req"
}
show 1 tools/call set_log_level "$ARGS"
STATE=$(echo "$RESPONSE" | python3 -c 'import json,sys; print(json.load(sys.stdin)["result"].get("requestState",""))')
[ -z "$STATE" ] && { echo "No input_required result, stopping."; exit 1; }
if [ "$ACTION" = "accept" ]; then CONTENT='{"approve":true}'; else CONTENT='{}'; fi
show 2 tools/call set_log_level "$ARGS" \
  "{\"inputResponses\":{\"approval\":{\"action\":\"$ACTION\",\"content\":$CONTENT}},\"requestState\":\"$STATE\"}"
