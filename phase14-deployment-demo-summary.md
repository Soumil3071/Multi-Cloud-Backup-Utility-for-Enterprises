# Phase 14: Deployment & Live Tomcat Demo Script

## 1. Overview
The Multi-Cloud Backup and Disaster Recovery Tool packages as a single, self-contained **Java EE 10 / Jakarta EE Web Archive (`multicloud-backup.war`)** targeting **Apache Tomcat 10.1+** with Java 17.

- Generated artifact: [`target/multicloud-backup.war`](file:///D:/Cloud%20Computing/target/multicloud-backup.war) (~21.6 MB)
- Contains all required dependencies (HikariCP, MySQL Connector, AWS SDK v2 S3, Google API Client, jBCrypt, SLF4J, Logback).

---

## 2. Prerequisites & Pre-Flight Checklist
1. **Java 17+**: Verified (`java -version`).
2. **MySQL 8.0**: Running in Docker container `mysql-backup` on port `3306`.
   ```bash
   docker ps
   # Container mysql-backup should report "Up"
   ```
3. **Apache Tomcat 10.1+**: Installed on host or extracted.
4. **Google Drive Credentials**: `client_secret.json` and `tokens/StoredCredential` present in the runtime root directory.
5. **Backblaze B2 Credentials**: Configured in `src/main/resources/config.properties` or set as environment variables (`B2_KEY_ID`, `B2_APPLICATION_KEY`, `B2_BUCKET_NAME`, `B2_ENDPOINT`).

---

## 3. Tomcat Deployment Instructions

### Option A: Direct Webapps Copy
1. Copy `target/multicloud-backup.war` to your Tomcat installation's `webapps/` folder:
   ```powershell
   Copy-Item "D:\Cloud Computing\target\multicloud-backup.war" -Destination "$TOMCAT_HOME\webapps\"
   ```
2. Start Tomcat:
   ```powershell
   & "$TOMCAT_HOME\bin\startup.bat"
   ```
3. Open your browser and navigate to:
   ```
   http://localhost:8080/multicloud-backup/
   ```

### Option B: Root Context Deployment
To deploy as the root context (accessible at `http://localhost:8080/`):
1. Rename `multicloud-backup.war` to `ROOT.war`.
2. Delete default `$TOMCAT_HOME\webapps\ROOT` folder and place `ROOT.war` inside `webapps/`.

---

## 4. Section 14 Live Demonstration Script (Step-by-Step for Evaluation)

Follow this 5-act demonstration script to showcase full compliance with the UCS553 / UCS531 project brief:

### Act 1: Authentication & Protection (Section 6 & 11)
1. Open `http://localhost:8080/multicloud-backup/` in your browser.
2. Notice the automatic redirect to `/login` enforced by `AuthFilter`.
3. Click "Don't have an account? Register".
4. Register a new account (e.g. `evaluator@university.edu`, password `StrongPassword123!`).
5. Log in. You are redirected to the clean, modern dashboard matching the Section 11 specifications.

### Act 2: Dual-Cloud Replication (Section 5.2 Flow A)
1. In the "Upload New Backup File" section, choose any test file (e.g. `report.pdf` or `dataset.csv` under 20MB).
2. Click **Start Multi-Cloud Backup**.
3. The dashboard displays the file immediately in the table with `PENDING` or `SYNCING` badges.
4. Within seconds, as the worker threads and `SyncOrchestrator` upload to Backblaze B2 and Google Drive, the 5-second AJAX polling script automatically updates the badges to green **`SUCCESS`**.
5. Check MySQL database:
   ```sql
   SELECT file_id, original_name, md5_hex, staging_path FROM backup_files;
   SELECT * FROM sync_jobs;
   ```
   *Notice:* `staging_path` is now `NULL`—the local file was deleted only after both cloud providers succeeded.

### Act 3: Proof of Failure Isolation (Provider Independence)
1. Simulate a provider outage (or examine the automated `Phase8SyncOrchestratorTest` proof):
   - When one cloud provider fails (e.g. network timeout or API rate limit), the other provider still completes upload to `SUCCESS`.
   - The failed provider enters `FAILED` with retry logs.
   - The local staging copy is safely **preserved** on disk until both reach `SUCCESS`.
2. In the dashboard table, click the red **Retry** button next to the failed provider:
   - Notice the status immediately switches back to `PENDING` and triggers re-synchronization.

### Act 4: Disaster Recovery with Automatic Fallback (Section 5.3 Flow B & 9.5)
1. Click the **Restore File** button next to any backed-up file in the dashboard.
2. The browser immediately downloads the original file.
3. Observe the server log and `restore_log` table:
   - File was retrieved, streaming MD5 checked against database `md5_hex`.
4. *Disaster Recovery Simulation (Fallback Proof)*:
   - Even if Backblaze B2 is temporarily unreachable or the object is deleted from B2, `RestoreService` automatically fails over to Google Drive.
   - The restored file is delivered byte-for-byte identical, and the `restore_log` table marks `used_fallback = 1`.

### Act 5: Self-Healing Watchdog (Section 5.4 Flow C)
1. Demonstrate how the background `Watchdog` thread periodically scans `sync_jobs`.
2. Any job left stranded in `SYNCING` due to an unexpected server crash or restart is automatically recovered back to `PENDING` within the timeout interval without manual database intervention.

