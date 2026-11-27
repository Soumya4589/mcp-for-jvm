#!/usr/bin/env bash
# Shows the full set_log_level approval exchange from curl (stateless MCP 2026-07-28, MRTR):
#   request 1 -> input_required (the question)  -> request 2 with your answer -> result
#   ./approval-demo.sh com.zaxxer.hikari DEBUG            asks you "Approve? [y/N]" (you are the human)
#   ./approval-demo.sh com.zaxxer.hikari DEBUG accept     answer given up front (or: decline, cancel)
cd "$(dirname "$0")"
LOGGER="${1:-com.zaxxer.hikari}"; LEVEL="${2:-DEBUG}"; ACTION="${3:-}"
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
if [ -z "$ACTION" ]; then
  # Play the client's part: show the server's question to the human and wait for the answer.
  QUESTION=$(echo "$RESPONSE" | python3 -c 'import json,sys; print(json.load(sys.stdin)["result"]["inputRequests"]["approval"]["params"]["message"])')
  echo; echo ">>> The server asks: $QUESTION"
  read -r -p ">>> Approve? [y/N, c = cancel] " ANSWER
  case "$ANSWER" in
    y|Y|yes) ACTION=accept ;;
    c|C) ACTION=cancel ;;
    *) ACTION=decline ;;
  esac
  echo ">>> Sending: $ACTION"; echo
fi
if [ "$ACTION" = "accept" ]; then CONTENT='{"approve":true}'; else CONTENT='{}'; fi
show 2 tools/call set_log_level "$ARGS" \
  "{\"inputResponses\":{\"approval\":{\"action\":\"$ACTION\",\"content\":$CONTENT}},\"requestState\":\"$STATE\"}"
