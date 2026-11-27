# broken-app runbook

## Limits
- Database pool (HikariCP): at most 10 connections. A request that cannot get one waits up to 30 s (connection-timeout), then fails.
- Heap: -Xmx256m (256 MB). JVM is Eclipse OpenJ9, so heap pools are named tenured-SOA, tenured-LOA, nursery-allocate, nursery-survivor.
- Expected: GET /checkout answers in under 1 s.

## Healthy values
- hikaricp.connections.pending = 0. Above 0 means requests are queuing for a connection.
- hikaricp.connections.active well below 10.
- jvm.memory.used (tag area:heap) stays flat over time and drops after GC.

## Known behaviour
- When the pool is exhausted, /actuator/health is slow too (its database check also waits for a connection). Metrics and thread dumps still answer.

## Allowed actions
- Read-only checks (health, metrics, thread dump) need no approval.
- Changing a log level is allowed only for com.zaxxer.hikari and demo.brokenapp, and only after a human approves.
