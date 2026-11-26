#!/usr/bin/env bash
# Checks whether jcmd GC.class_histogram on this JVM (OpenJ9) shows broken-app's /leak memory leak.
# Read-only for the app except /leak and /leak/reset. Does not restart the app.
# Full raw output goes to histogram-check.log next to this script.
set -uo pipefail
cd "$(dirname "$0")"
LOG=histogram-check.log
exec > >(tee "$LOG") 2>&1

BASE=http://localhost:8080
JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 21)}"
JCMD="$JAVA_HOME/bin/jcmd"
MB=1048576

# 1. Find the JVM on port 8080
PID=$(lsof -nP -t -iTCP:8080 -sTCP:LISTEN | head -1)
if [ -z "$PID" ]; then
  echo "ERROR: nothing is listening on port 8080. Start broken-app first (./run.sh)." >&2
  exit 1
fi
echo "PID on port 8080: $PID"
echo "--- java -version ($JAVA_HOME)"
"$JAVA_HOME/bin/java" -version 2>&1
echo "--- JVM of PID $PID (jcmd VM.version is not on OpenJ9, so: process command line)"
ps -o command= -p "$PID"

heap_used() {
  curl -s "$BASE/actuator/metrics/jvm.memory.used?tag=area:heap" \
    | python3 -c 'import json,sys; print(int(json.load(sys.stdin)["measurements"][0]["value"]))' 2>/dev/null \
    || echo "n/a"
}

# Runs one histogram variant, prints its top 8 lines, saves the full output to $2.
# If jcmd fails, prints the error and carries on.
histogram() {
  local label="$1" out="$2"; shift 2
  echo "--- jcmd $PID GC.class_histogram $* ($label)"
  if "$JCMD" "$PID" GC.class_histogram "$@" > "$out" 2>&1 && head -3 "$out" | grep -q 'class name'; then
    head -8 "$out"
  else
    echo "jcmd GC.class_histogram $* FAILED:"; cat "$out"; : > "$out"
  fi
}

# Bytes of [B (byte[]) from a full histogram file (columns: num, count, total size, class name)
bytes_of_B() {
  awk '$4 == "[B" { print $3; found=1 } END { if (!found) print "n/a" }' "$1"
}

TMP=$(mktemp -d)
snapshot() {
  local phase="$1"
  echo; echo "===== $phase ====="
  eval "${phase}_HEAP=$(heap_used)"
  echo "heap used (area:heap): $(eval echo \$${phase}_HEAP) bytes"
  histogram "default" "$TMP/$phase-default.txt"
  histogram "all" "$TMP/$phase-all.txt" all
  echo "(full histograms: $phase [B line, default: $(grep -E ' \[B$' "$TMP/$phase-default.txt"); all: $(grep -E ' \[B$' "$TMP/$phase-all.txt"))"
}

# 2. Baseline
echo; echo "===== reset + GC ====="
curl -s "$BASE/leak/reset"; echo
echo "--- jcmd $PID GC.run"
"$JCMD" "$PID" GC.run 2>&1 || echo "jcmd GC.run FAILED (see above), carrying on"
sleep 3
snapshot BEFORE

# 3. Leak 150 MB
echo; echo "===== calling /leak 150 times ====="
LAST=""
for i in $(seq 1 150); do LAST=$(curl -s "$BASE/leak"); done
echo "last response: $LAST"
COUNT=$(echo "$LAST" | grep -oE '[0-9]+' | head -1)
if [ "${COUNT:-0}" -eq 150 ]; then echo "leak count OK: 150"; else echo "WARNING: leak count is ${COUNT:-unknown}, expected 150"; fi

# 4. Immediately after
snapshot AFTER

# 5. Comparison
mb() { [ "$1" = "n/a" ] && echo "n/a" || awk -v b="$1" -v m=$MB 'BEGIN { printf "%.1f", b / m }'; }
verdict() {
  if [ "$1" = "n/a" ] || [ "$2" = "n/a" ]; then echo "no data (command failed or no [B line)"; return; fi
  awk -v a="$1" -v b="$2" -v m=$MB 'BEGIN { if ((b - a) / m >= 100) print "histogram shows the leak"; else print "histogram does NOT show the leak" }'
}

echo; echo "===================== COMPARISON ====================="
printf "%-34s %12s %12s %12s\n" "" "before MB" "after MB" "grew MB"
row() {
  local name="$1" a="$2" b="$3" g="n/a"
  [ "$a" != "n/a" ] && [ "$b" != "n/a" ] && g=$(awk -v a="$a" -v b="$b" -v m=$MB 'BEGIN { printf "%.1f", (b - a) / m }')
  printf "%-34s %12s %12s %12s\n" "$name" "$(mb "$a")" "$(mb "$b")" "$g"
}
row "heap used (actuator, area:heap)" "$BEFORE_HEAP" "$AFTER_HEAP"
for v in default all; do
  A=$(bytes_of_B "$TMP/BEFORE-$v.txt"); B=$(bytes_of_B "$TMP/AFTER-$v.txt")
  row "[B in GC.class_histogram ($v)" "$A" "$B"
  echo "    verdict ($v): $(verdict "$A" "$B")"
done
echo "======================================================"

# 6. Back to normal
echo; echo "--- cleanup"
curl -s "$BASE/leak/reset"; echo
rm -rf "$TMP"
echo "Full raw output saved to $(pwd)/$LOG"
