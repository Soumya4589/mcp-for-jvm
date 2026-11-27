# MCP diagnostics demo (talk on Nov 28, 2026)

Talk: "Ask Your App What's Wrong: An MCP Server for Spring Boot and the JVM" (Code on JVM Chennai, 35 min + Q&A).
This repo is the live demo. Priority is a demo that works on one laptop, offline, not a production system.

## Layout
- `broken-app/`: Spring Boot app with two deliberate faults (the patient).
- `diag-mcp-server/`: Quarkus MCP server (a separate process, "sidecar") that diagnoses broken-app through its Actuator endpoints.
- `docs/`: notes, demo script, recorded fallback.

## Environment
- macOS, Apple Silicon. Java 21 on Eclipse OpenJ9 (not HotSpot). Check `java -version` before assuming HotSpot behaviour.
- OpenJ9 differs from HotSpot: JFR is probably unsupported and `jcmd` has a smaller command set. Verify each diagnostic command on this JVM before relying on it. Prefer Actuator endpoints and `ThreadMXBean`, which work on any JVM.
- Spring Boot 4.x for broken-app. Quarkus for the MCP server (use the Quarkus MCP Server extension version that supports the 2026-07-28 MCP spec, and check its official docs for the current version and setup).
- Fallback plan: if Quarkus blocks us, move the MCP server into a Spring AI 2.0.x project instead. Do not switch without asking.

## broken-app
- In-memory H2, default HikariCP pool of 10, connection-timeout 30000, open-in-view false.
- `GET /checkout`: @Transactional, runs `SELECT 1`, then `Thread.sleep(5000)` while holding the connection (Fault A: pool exhaustion).
- `GET /leak`: adds `new byte[1_000_000]` to a static list per call; `GET /leak/reset` clears it (Fault B: memory leak). Run with `-Xmx256m`.
- Actuator on port 8080: health, metrics, threaddump, loggers.
- Scripts: `run.sh`, `load.sh` (30 concurrent /checkout), `leak.sh`.

## diag-mcp-server
- Port 8081, Streamable HTTP, bind to localhost only.
- Calls broken-app's Actuator at http://localhost:8080/actuator.
- Tools (read-only unless noted):
  1. `get_health`
  2. `get_metric(name)`: e.g. hikaricp.connections.pending, jvm.memory.used
  3. `get_thread_dump`: SUMMARIZED. Group threads by state and top stack frame, e.g. "20 threads TIMED_WAITING in HikariPool.getConnection, 10 in Thread.sleep (CheckoutService.checkout)". Never return the raw dump.
  4. `set_log_level(logger, level)`: changes state, so it must ask the human for approval (MCP elicitation / input_required, retry with the answer) before acting.
  5. Optional, only if it works on OpenJ9: `get_heap_histogram` (top 10 classes by size).
- Also, if time allows: one prompt ("diagnose-slow-service") and one resource (short runbook with pool size and limits).
- Tool descriptions matter: the model picks tools by reading them. Write them clearly.

## Rules for working in this repo
- Do not invent APIs, annotations, versions or config keys from memory. Read the official docs or the library source, then write code. Tell me what you verified.
- Smallest thing that works. No extra features, no auth, no database beyond H2.
- After each step: run it, show me the output, then commit.
- Always keep the demo runnable offline. No network calls except localhost.
- Explain briefly what each file does, because I have to present it.

## Demo beats (3 max)
1. Context: prompt and resource.
2. Find the cause: read-only tools while `load.sh` runs.
3. Risky action pauses for approval (`set_log_level`).
Recorded fallback video of the full demo is required.
