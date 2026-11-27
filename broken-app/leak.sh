#!/usr/bin/env bash
# Fault B: call GET /leak N times (default 150), each keeps 1 MB on the heap.
# Undo with: curl http://localhost:8080/leak/reset
N="${1:-150}"
for i in $(seq 1 "$N"); do
  curl -s http://localhost:8080/leak; echo
  sleep 1
done
