# Phase 9: Background Watchdog & Self-Healing Summary

## 1. Goal & Requirements
- **Goal**: Implement background self-healing for sync jobs that become stuck in the `SYNCING` state due to unexpected server restarts, crashes, or abrupt network dropouts (Section 5.4 Flow C: Self-healing).
- **Core Mechanism**:
  - Periodically scan `sync_jobs` for rows stuck in `SYNCING` where `started_at < NOW() - INTERVAL timeout SECOND`.
  - Automatically reset these jobs to `PENDING` with cleared timestamps, enabling `JobPoller` and `SyncOrchestrator` to pick them back up without human intervention.
  - Leave jobs that are actively syncing within the timeout threshold, as well as terminal jobs (`SUCCESS`, `FAILED`), untouched.

## 2. Key Java Concepts vs. MERN Analogies

| Concept | Java EE / Enterprise Java Implementation | MERN (Node.js / Express / Mongo) Equivalent |
| :--- | :--- | :--- |
| **Periodic Background Daemon** | `ScheduledExecutorService.scheduleWithFixedDelay()` running on a daemon thread. | `node-cron` scheduled task or `setInterval` worker loop. |
| **Stuck Job Recovery** | SQL `UPDATE sync_jobs SET status='PENDING' WHERE status='SYNCING' AND started_at < NOW() - INTERVAL ? SECOND`. | BullMQ / Agenda stalled job watchdog or MongoDB `findAndModify` stale lock cleanup. |
| **Lifecycle Safety** | Implements `AutoCloseable` with graceful `awaitTermination()` shutdown logic. | `process.on('SIGTERM', () => clearInterval(interval))` shutdown hook. |

## 3. Files Created & Modified
- [`Watchdog.java`](file:///D:/Cloud%20Computing/src/main/java/edu/cool/backup/service/Watchdog.java):
  - Configurable timeout threshold (defaults to `WATCHDOG_TIMEOUT_SECONDS=120`).
  - Thread-safe start/close lifecycle with `ScheduledExecutorService`.
  - `runOnce()` method for immediate testing and ad-hoc execution.
- [`Phase9WatchdogTest.java`](file:///D:/Cloud%20Computing/src/test/java/edu/cool/backup/Phase9WatchdogTest.java):
  - Verified stuck jobs older than threshold transition from `SYNCING` back to `PENDING`.
  - Verified actively syncing jobs (< threshold) are preserved in `SYNCING`.
  - Verified terminal states (`SUCCESS`, `FAILED`) are never modified.

## 4. Test Results
- **Phase 9 Test**: 3/3 passed.
- **Full Regression Test Suite**: 37/37 passed across all 9 phases:
  - Phase 1 (Scaffolding & Config)
  - Phase 2 (MySQL HikariCP Schema)
  - Phase 3 (Interface & Exceptions)
  - Phase 4 (Backblaze B2 S3 API)
  - Phase 5 (Google Drive API v3)
  - Phase 6 (BCrypt Authentication)
  - Phase 7 (Validation & Staging)
  - Phase 8 (SyncOrchestrator Concurrency & Retries)
  - Phase 9 (Watchdog Self-Healing)

