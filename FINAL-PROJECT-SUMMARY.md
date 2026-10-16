# Multi-Cloud Backup & Disaster Recovery Tool: Final Project Summary

**Courses**: UCS553 Enterprise Web Application Development & UCS531 Cloud Computing  
**Technology Stack**: Java 17, Jakarta EE 10 / Tomcat 10, MySQL 8.0, AWS SDK for Java v2 (Backblaze B2 S3 API), Google Drive API v3 (OAuth 2.0), HikariCP, jBCrypt, Logback / SLF4J, JUnit 5, Mockito.

---

## 1. Executive Summary & Architectural Overview

The **Multi-Cloud Backup & Disaster Recovery Tool** is a production-grade enterprise web application designed to eliminate single points of failure in cloud storage. Instead of relying on a single vendor, every file backed up into the system is asynchronously replicated across **two independent free-tier cloud providers**:
1. **Primary Provider (Backblaze B2)**: Integrated via AWS SDK v2 over an S3-compatible API.
2. **Secondary Provider (Google Drive)**: Integrated via Google API Client Libraries over Drive API v3 with OAuth 2.0 (`drive.file` scoped).

### Core Architectural Invariants:
- **Zero Raw File Storage in Database**: The MySQL 8 database stores *only* file metadata (MD5 checksum, size, timestamps, per-provider sync statuses, and disaster recovery audit logs). Raw file bytes are never stored in the database.
- **Fail-Safe Staging Deletion**: When an upload is received, it is staged on local disk. Staging copies are deleted **if and only if** both cloud providers report `SUCCESS`. If any provider fails, the local copy is retained for automatic retries.
- **Self-Healing Watchdog**: A background scheduled daemon automatically detects and recovers jobs stuck in `SYNCING` (e.g. from server crashes or sudden network cutoffs) without human intervention.
- **Disaster Recovery with Automatic Fallback**: File downloads prioritize Backblaze B2. If Backblaze is unreachable or returns corrupted bytes, the system automatically falls back to Google Drive, validates the MD5 checksum, delivers the file to the user, and audits the fallback in the database.

---

## 2. Java EE vs. MERN Architecture Comparison Guide

To bridge Java EE and the MERN stack:

| Component / Layer | Java EE Implementation | MERN (Node.js / Express / Mongo) Analogy |
| :--- | :--- | :--- |
| **HTTP Handlers** | `HttpServlet` (`UploadServlet`, `RestoreServlet`, `LoginServlet`) annotated with `@WebServlet` | Express Router controllers: `router.post('/upload', ...)`, `router.get('/restore', ...)` |
| **Middleware & Guards** | `AuthFilter` implementing `jakarta.servlet.Filter` | Express authentication middleware (`ensureAuthenticated(req, res, next)`) |
| **Database Access** | Data Access Objects (`UserDAO`, `BackupFileDAO`, `SyncJobDAO`) using JDBC `PreparedStatement` & HikariCP | Mongoose / Prisma data models and repositories (`User.create()`, `File.findOne()`) |
| **Connection Pooling** | `HikariCP` connection pool with high-concurrency connection recycling | Mongoose default internal MongoDB connection pool |
| **View Layer** | Jakarta Server Pages (`JSP`) styled with CSS3 variables and client-side AJAX polling | Server-Side React (`Next.js`), EJS templates, or React SPA frontend |
| **Background Orchestration**| `ScheduledExecutorService` & fixed thread pool worker queues | BullMQ / Agenda background job workers backed by Redis |
| **Password Security** | `jBCrypt` generating 12-round salted blowfish hashes | `bcryptjs` / `bcrypt` with salt rounds = 12 |

---

## 3. Completed Phases & Deliverables Matrix

Every phase specified in the project plan has been fully implemented, verified, and documented:

| Phase | Description | Key Deliverables & Classes | Tests Passed | Summary Link |
| :---: | :--- | :--- | :---: | :---: |
| **0 & 1** | Scaffolding, Logging, Config | `pom.xml`, `ConfigLoader.java`, `logback.xml`, `.gitignore` | 2/2 | [`phase1-scaffolding-summary.md`](file:///D:/Cloud%20Computing/phase1-scaffolding-summary.md) |
| **2** | MySQL Database & Pool | `schema.sql`, `DbConnectionManager.java` (HikariCP) | 4/4 | [`phase2-database-summary.md`](file:///D:/Cloud%20Computing/phase2-database-summary.md) |
| **3** | Interface & Exceptions | `CloudProvider.java`, `BackupException.java` hierarchy | 5/5 | [`phase3-exceptions-interface-summary.md`](file:///D:/Cloud%20Computing/phase3-exceptions-interface-summary.md) |
| **4** | Provider A (Backblaze B2) | `B2Provider.java`, `ChecksumUtil.java` (AWS SDK v2 S3 API) | 4/4 | [`phase4-provider-b2-summary.md`](file:///D:/Cloud%20Computing/phase4-provider-b2-summary.md) |
| **5** | Provider B (Google Drive) | `GoogleDriveAuthorizer.java`, `DriveProvider.java` (Drive v3) | 5/5 | [`phase5-provider-drive-summary.md`](file:///D:/Cloud%20Computing/phase5-provider-drive-summary.md) |
| **6** | Authentication & Session | `UserDAO.java`, `AuthFilter.java`, `login.jsp`, `register.jsp` | 4/4 | [`phase6-auth-summary.md`](file:///D:/Cloud%20Computing/phase6-auth-summary.md) |
| **7** | Upload, Validation, Staging | `FileValidator.java`, `UploadServlet.java`, `LocalFolderWatcher.java` | 5/5 | [`phase7-upload-validation-summary.md`](file:///D:/Cloud%20Computing/phase7-upload-validation-summary.md) |
| **8** | SyncOrchestrator & Poller | `SyncOrchestrator.java`, `JobPoller.java` (4-thread pool, 3 proofs) | 5/5 | [`phase8-orchestrator-summary.md`](file:///D:/Cloud%20Computing/phase8-orchestrator-summary.md) |
| **9** | Watchdog Self-Healing | `Watchdog.java` (periodic reset of stale `SYNCING` jobs) | 3/3 | [`phase9-watchdog-summary.md`](file:///D:/Cloud%20Computing/phase9-watchdog-summary.md) |
| **10** | Restore & Disaster Recovery | `RestoreService.java`, `RestoreServlet.java`, `RestoreLogDAO.java` | 3/3 | [`phase10-restore-summary.md`](file:///D:/Cloud%20Computing/phase10-restore-summary.md) |
| **11** | Status API & Dashboard UI | `StatusApiServlet.java`, `DashboardServlet.java`, `dashboard.jsp` | 3/3 | [`phase11-dashboard-summary.md`](file:///D:/Cloud%20Computing/phase11-dashboard-summary.md) |
| **12** | Global Error Handling | `web.xml` error pages, `404.jsp`, `error.jsp` | Verified | [`phase12-error-handling-summary.md`](file:///D:/Cloud%20Computing/phase12-error-handling-summary.md) |
| **13** | Testing Review & Suite | 11 comprehensive test classes verifying all happy & failure paths | **43/43** | [`phase13-testing-review-summary.md`](file:///D:/Cloud%20Computing/phase13-testing-review-summary.md) |
| **14** | Deployment & Packaging | Packaged `target/multicloud-backup.war`, live demo script | Verified | [`phase14-deployment-demo-summary.md`](file:///D:/Cloud%20Computing/phase14-deployment-demo-summary.md) |
| **15** | Final Project Summary | Master architectural review and submission summary document | Complete | [`FINAL-PROJECT-SUMMARY.md`](file:///D:/Cloud%20Computing/FINAL-PROJECT-SUMMARY.md) |

---

## 4. Key Verification Proofs

As required by Section 8 & Section 13:
1. **Proof 1 (Staging Lifecycle)**: When both providers succeed, staging files are deleted from disk and `backup_files.staging_path` is cleared to `NULL`.
2. **Proof 2 (Provider Isolation)**: When one cloud provider fails (e.g. simulated network timeout), the other provider still completes normally. The failed provider is recorded as `FAILED`, and the local file is preserved.
3. **Proof 3 (Concurrent Threading)**: 3 files (6 sync jobs) execute concurrently across worker threads with max concurrency logged.
4. **Proof 4 (Automatic Fallback)**: In `Phase10RestoreTest`, when the primary provider throws a simulated 503 error, the system automatically falls back to Google Drive, downloads the file, verifies the MD5 checksum, and logs `used_fallback = true`.
5. **Proof 5 (Self-Healing Watchdog)**: In `Phase9WatchdogTest`, jobs stranded in `SYNCING` past the timeout threshold are automatically reset to `PENDING` without manual intervention.

---

## 5. Artifacts and How to Run

1. **MySQL 8.0**: Ensure the Docker container is active:
   ```powershell
   docker start mysql-backup
   ```
2. **Build and Run All 43 Automated Tests**:
   ```powershell
   & "D:\apache-maven-3.9.6\bin\mvn.cmd" test
   ```
3. **Deploy to Apache Tomcat 10.1+**:
   Copy [`target/multicloud-backup.war`](file:///D:/Cloud%20Computing/target/multicloud-backup.war) into Tomcat's `webapps/` folder, run `startup.bat`, and visit:
   ```
   http://localhost:8080/multicloud-backup/
   ```

