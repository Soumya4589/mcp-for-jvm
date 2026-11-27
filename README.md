# MCP for the JVM: ask your app what's wrong

> **For learning only.** This is a demo for a conference talk, not a production-ready app.
> It has no authentication, it contains deliberate bugs, and it is meant to run on one laptop.
> Do not deploy it or point it at a real application.

An AI assistant (Claude Code) diagnoses a slow Spring Boot app by talking to a small
[MCP](https://modelcontextprotocol.io) server. The server reads the app's Spring Boot Actuator
endpoints and gives the model a few clear tools.

```
Claude Code  --MCP (HTTP)-->  diag-mcp-server  --HTTP-->  broken-app /actuator
                              (Quarkus, :8081)            (Spring Boot, :8080)
```

From the talk "Ask Your App What's Wrong: An MCP Server for Spring Boot and the JVM".

## What's in the repo

| Folder | What it is |
|---|---|
| `broken-app/` | The "patient": a Spring Boot app with two deliberate bugs. |
| `diag-mcp-server/` | The MCP server that diagnoses `broken-app` through Actuator. |
| `docs/demo-script.md` | Step-by-step run sheet for the live demo. |
| `.mcp.json` | Tells Claude Code where the MCP server is. |

**The two bugs in broken-app**
- `GET /checkout` holds a database connection for 5 seconds. With a pool of 10, a few
  concurrent requests exhaust the pool and everything else waits. (`load.sh` triggers it.)
- `GET /leak` keeps 1 MB on the heap per call and never frees it. (`leak.sh` triggers it,
  `GET /leak/reset` clears it.)

**What the MCP server offers**
- Tools:
  - `get_health`: the app's health status.
  - `get_metric`: one Actuator metric, for example `hikaricp.connections.pending`.
  - `get_thread_dump`: a short summary of the threads, grouped by what they are waiting on.
  - `set_log_level`: changes a log level, and asks the human to approve first.
- A resource: a short runbook (`runbook://broken-app`) with the app's limits.
- A prompt: `diagnose-slow-service`, step-by-step instructions for finding the problem.

## Built with

- Java 21. Tested only with IBM Semeru 21 (Eclipse OpenJ9) on macOS, Apple Silicon.
- broken-app: Spring Boot 4.2, HikariCP, in-memory H2 database.
- diag-mcp-server: Quarkus 3.40 with Quarkus MCP Server 2.1.0 (MCP spec 2026-07-28, Streamable HTTP).
- Gradle wrapper included, so you don't need to install Gradle.

## Run it yourself

### 1. Requirements
- JDK 21. The `run.sh` scripts use macOS's `/usr/libexec/java_home -v 21`; on Linux, set `JAVA_HOME` first.
- `curl`, `bash` and `python3` (used by the helper scripts).
- The first build needs internet to download Gradle and the libraries. After that everything runs offline.

### 2. Start the app (terminal 1)
```bash
cd broken-app
./run.sh
```
Check it: `curl localhost:8080/actuator/health` should show `"status":"UP"`.

### 3. Start the MCP server (terminal 2)
```bash
cd diag-mcp-server
./run.sh
```
It listens on `http://localhost:8081/mcp`, localhost only.

### 4. Try the MCP server with curl (terminal 3)
```bash
cd diag-mcp-server
./mcp-call.sh tools/list
./mcp-call.sh tools/call get_metric '{"name":"hikaricp.connections.pending"}'
```
Now break the app and look again:
```bash
../broken-app/load.sh &
./mcp-call.sh tools/call get_thread_dump
```
You'll see about 90 threads waiting in `HikariPool.getConnection`, called from `CheckoutService.checkout`.

Try the approval flow; it asks you `Approve? [y/N]` in between:
```bash
./approval-demo.sh com.zaxxer.hikari DEBUG
```

### 5. Connect Claude Code
1. Keep both apps running.
2. Open a **new** Claude Code session in the repo's root folder. It reads `.mcp.json` and
   connects to the server as `diag`. Approve the server if asked.
3. Ask:
   ```
   List the tools, prompts and resources the diag MCP server provides.
   ```
4. Run `broken-app/load.sh`, then type:
   ```
   /mcp__diag__diagnose-slow-service checkout is slow
   ```

The full demo, with what to say and what to expect, is in [`docs/demo-script.md`](docs/demo-script.md).

### Clean up
```bash
curl -X POST -H 'Content-Type: application/json' -d '{}' localhost:8080/actuator/loggers/com.zaxxer.hikari
curl localhost:8080/leak/reset
```
Stop both apps with Ctrl-C.

## Known limitations

- **Approval in the Claude desktop app:** `set_log_level` asks for approval with MCP elicitation.
  In our tests the desktop app's Code tab declined the request immediately without showing a
  dialog, so the server (correctly) changed nothing. `approval-demo.sh` shows the same exchange from curl.
- **No heap histogram tool:** OpenJ9's class histogram did not show the `/leak` leak, so the
  memory leak is diagnosed from the `jvm.memory.used` metric instead.
- **Only tested on one setup:** Java 21 on OpenJ9, macOS. Other JVMs and operating systems may need small changes.
