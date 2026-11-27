# Demo run sheet: "Ask Your App What's Wrong"

Everything runs on this laptop, offline. Three beats, about 10 minutes.

| What | Where |
|---|---|
| broken-app (the patient) | Terminal 1, port 8080 |
| diag-mcp-server (the MCP server) | Terminal 2, port 8081, log stays visible |
| Demo commands (load, curl, approval) | Terminal 3, in `mcp-jvm/` |
| MCP client | A **new** Claude Code session in the `mcp-jvm` folder |

All commands below assume this folder:
```bash
cd "/Users/soumya/Documents/Soumya/Tech/Java proj/mcp-jvm"
```

---

## 0. Before the talk (15 minutes before)

### 0.1 Start the two apps
Terminal 1:
```bash
cd "/Users/soumya/Documents/Soumya/Tech/Java proj/mcp-jvm/broken-app" && ./run.sh
```
Terminal 2:
```bash
cd "/Users/soumya/Documents/Soumya/Tech/Java proj/mcp-jvm/diag-mcp-server" && ./run.sh
```
Wait for `Listening on: http://localhost:8081` in Terminal 2.

### 0.2 Check the starting state (Terminal 3)
```bash
curl -s localhost:8080/actuator/health; echo
curl -s localhost:8080/leak/reset; echo
curl -s localhost:8080/actuator/loggers/com.zaxxer.hikari; echo
./diag-mcp-server/mcp-call.sh tools/list | grep -o '"name":"[a-z_]*"'
```
Expect: `"status":"UP"`, `leak cleared`, `{"effectiveLevel":"INFO"}`, and the four tools
get_health, get_metric, get_thread_dump, set_log_level.

If the logger is not INFO (left over from a rehearsal), reset it:
```bash
curl -s -X POST -H 'Content-Type: application/json' -d '{}' localhost:8080/actuator/loggers/com.zaxxer.hikari
```

### 0.3 Connect Claude Code to the MCP server
The connection is already in the repo: `.mcp.json` at the root of `mcp-jvm`.
```json
{ "mcpServers": { "diag": { "type": "http", "url": "http://localhost:8081/mcp" } } }
```
1. Start diag-mcp-server first (0.1). Claude Code connects when a session starts.
2. In the Claude desktop app, Code tab, start a **new session** with the folder `mcp-jvm`.
   A session started before the server was running, or before `.mcp.json` existed, does not see `diag`.
3. If Claude Code asks to approve the project MCP server `diag`, approve it.
4. If Claude Code asks permission to use a `diag` tool during the demo, allow it.

Send this first message to check the connection (do this before going on stage, in the session you will present):
```
List the tools, prompts and resources the diag MCP server provides. Don't call any tools.
```
Expect: 4 tools, the prompt `diagnose-slow-service`, the resource `runbook://broken-app`.
If `diag` is missing: check Terminal 2 is running, then start another new session.

---

## Beat 1: Context, prompt and resource (2 min)

**Say:** an MCP server gives the model more than tools: a resource (our runbook) and a prompt (how to diagnose).

In Claude Code:
```
@diag:runbook://broken-app Summarize the limits and healthy values of broken-app in three lines.
```
Expect: pool of 10 connections, 30 s connection timeout, 256 MB heap, pending should be 0.

**Show:** `diag-mcp-server/src/main/resources/runbook.md` and `DiagnosePrompt.java` (the prompt embeds the runbook).

---

## Beat 2: Find the cause with read-only tools (4 min)

**Say:** checkout is slow in production. We don't know why. Ask the app.

1. Terminal 3, start the load (100 concurrent `/checkout`, the pool stays full for about 30 s):
   ```bash
   ./broken-app/load.sh
   ```
2. **Immediately**, in Claude Code, type the prompt as a slash command:
   ```
   /mcp__diag__diagnose-slow-service checkout is slow
   ```
   (Type `/diag` or `/mcp` and pick it from the autocomplete if the name differs.)

Expect Claude to call get_health, get_metric and get_thread_dump and answer:
- `get_health` times out after 3 s: the health check also waits for a DB connection (runbook says so).
- `hikaricp.connections.pending` around 90, `hikaricp.connections.active` = 10 (the max).
- Thread dump summary: about 90 threads `TIMED_WAITING in SynchronousQueue.poll in HikariPool.getConnection <- app: CheckoutService.checkout`
  and 10 `TIMED_WAITING in Thread.sleep in CheckoutService.checkout`.
- Cause: checkout holds a connection during slow work. Fix: shorten the transaction, not a bigger pool.

**Show:** `ThreadDumpTool.java`: the raw dump is ~120 KB, the model gets ~1.3 KB grouped by state and frame.

If the load ended before Claude got the metrics (pending = 0), run `./broken-app/load.sh` again and say:
```
The load is running again. Check the pool and thread dump now.
```

---

## Beat 3: A risky action pauses for approval (3 min)

**Say:** reading is safe. Changing the app is not, so the server asks a human first.

### 3.1 Ask Claude to change the log level
In Claude Code:
```
Turn on DEBUG logging for com.zaxxer.hikari so we can see the pool activity.
```
Expect: Claude calls set_log_level and gets **"cancelled by user"**, without a dialog.

**Point at Terminal 2:**
```
set_log_level: asking user to approve com.zaxxer.hikari INFO -> DEBUG
set_log_level: com.zaxxer.hikari -> DEBUG cancelled by user (action=DECLINE)
```
**Say:** the server asked. This client answered "decline" within milliseconds, without showing me a dialog.
No answer means no, so nothing changed. Let me play the client myself and show the protocol.

### 3.2 Play the client with curl (Terminal 3)
```bash
./diag-mcp-server/approval-demo.sh com.zaxxer.hikari DEBUG
```
- REQUEST 1: the tool call. RESPONSE 1: `"resultType": "input_required"` with the question and a `requestState`.
- The script asks:
  ```
  >>> The server asks: Change the log level of 'com.zaxxer.hikari' in broken-app from INFO to DEBUG?
  >>> Approve? [y/N, c = cancel]
  ```
- First time, answer **n**: RESPONSE 2 is `cancelled by user`.
- Run it again and answer **y**: RESPONSE 2 is `was INFO, now DEBUG`.
  Terminal 2 shows `CHANGED com.zaxxer.hikari was INFO, now DEBUG (approved by user)`.

### 3.3 Prove it on the app
```bash
curl -s localhost:8080/actuator/loggers/com.zaxxer.hikari; echo
```
Expect `{"configuredLevel":"DEBUG","effectiveLevel":"DEBUG"}`. Optional: run `./broken-app/load.sh` and Terminal 1 fills with HikariCP debug lines.

### 3.4 Optional: the approval cannot be reused
```bash
./diag-mcp-server/approval-demo.sh com.zaxxer.hikari DEBUG accept
```
The level is already DEBUG, so the question changes and an old approval would not match.
**Say:** `requestState` is signed by the server (HMAC of logger, level and current level), so a client can't forge or replay an approval.

**Show:** `LogLevelTool.java`, the three branches: ask (input_required), check requestState, change only on accept.

---

## After the demo: reset
```bash
curl -s -X POST -H 'Content-Type: application/json' -d '{}' localhost:8080/actuator/loggers/com.zaxxer.hikari
curl -s localhost:8080/leak/reset; echo
```

## Optional extra for Q&A: the memory leak
```bash
./broken-app/leak.sh 100
```
Then in Claude Code:
```
Is broken-app's heap growing? Check jvm.memory.used with tag area:heap twice, a few seconds apart.
```
Reset with `curl -s localhost:8080/leak/reset`. (OpenJ9's class histogram does not show this leak, which is why there is no heap histogram tool.)

---

## If something fails on stage
| Problem | Do this |
|---|---|
| Claude doesn't see `diag` | Server must be running before the session starts. Start a new session. |
| A diag tool says "Cannot reach ... Is broken-app running?" | Terminal 1 died. Run `./run.sh` again (takes ~10 s). |
| get_health times out | Expected under load. Say so and go on. |
| Pending = 0 when Claude checks | Load finished. Rerun `load.sh`, ask again. |
| Claude Code fails completely | Same beats with curl, see below. Or play the recorded video. |

Curl fallback for beats 1 and 2 (Terminal 3):
```bash
./diag-mcp-server/mcp-call.sh resources/read runbook://broken-app
./broken-app/load.sh &
./diag-mcp-server/mcp-call.sh tools/call get_metric '{"name":"hikaricp.connections.pending"}'
./diag-mcp-server/mcp-call.sh tools/call get_thread_dump
```

The recorded fallback video of the full demo is required: record this run sheet end to end once rehearsed.
