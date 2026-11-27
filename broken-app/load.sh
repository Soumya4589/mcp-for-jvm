#!/usr/bin/env bash
# Fault A: fire 30 concurrent GET /checkout. Pool is 10, so 20 requests queue for a connection.
URL="${URL:-http://localhost:8080/checkout}"
for i in $(seq 1 50); do
  curl -s -o /dev/null -w "request $i: %{http_code} in %{time_total}s\n" "$URL" &
done
wait
