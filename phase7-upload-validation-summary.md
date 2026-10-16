# Phase 7 Summary: Upload, Validation, Staging, and Local Watcher

## 1. What Was Built
* **Data Models (`edu.cool.backup.model`)**:
  - `BackupFile`: Represents logical backup entity (`fileId`, `userId`, `originalName`, `storedName`, `sizeBytes`, `md5Hex`, `stagingPath`, `createdAt`). Includes `hasStagingCopy()` and `deleteStagingCopy()` helpers.
  - `SyncJob`: Represents per-provider sync status (`jobId`, `fileId`, `provider`, `status`, `remoteId`, `attempts`, `lastError`, `startedAt`, `lastSyncedAt`) with `SyncStatus` enum (`PENDING`, `SYNCING`, `SUCCESS`, `FAILED`).

* **Data Access Objects (`edu.cool.backup.dao`)**:
  - `BackupFileDAO`: Manages database operations on `backup_files` (`insert`, `findById`, `findByUserId`, `clearStagingPath`, `delete`).
  - `SyncJobDAO`: Manages per-provider jobs (`createJob`, `findByFileId`, `successfulJobs`, `allSucceeded`, `claimJob` using atomic conditional UPDATE, `markSyncing`, `markSuccess`, `recordError`, `markFailed`, `resetJobForManualRetry`, `resetStuckJobs`).

* **File Validator (`edu.cool.backup.service.FileValidator`)**:
  - Validates file size against `MAX_UPLOAD_MB` (default 20 MB). Throws `FileTooLargeException`.
  - Validates extension against `ALLOWED_EXTENSIONS` (`pdf,docx,png,jpg,txt,zip,csv`). Throws `DisallowedFileTypeException`.
  - Sanitizes submitted file paths using `safeName()` to prevent path traversal attacks (`../../` stripped).

* **Upload Controller (`edu.cool.backup.controller.UploadServlet`)**:
  - Multipart HTTP handler mapped to `/upload` (`@MultipartConfig`).
  - Validates uploaded file through `FileValidator`.
  - Stages file locally into `STAGING_DIR` (`./staging`) with unique name (`UUID_safeName`).
  - Calculates MD5 checksum using `ChecksumUtil`.
  - Records **1 row** in `backup_files` and **2 rows** in `sync_jobs` (one `'B2'`, one `'GOOGLE_DRIVE'`, both `'PENDING'`).
  - Clean separation: raw bytes staged on disk, only metadata stored in MySQL. No cloud sync triggered yet (prepared for Phase 8).

* **Folder Watcher (`edu.cool.backup.service.LocalFolderWatcher`)**:
  - Daemon service utilizing `java.nio.file.WatchService`.
  - Listens for `ENTRY_CREATE` events on watched directories.
  - Ingests newly saved files automatically, staging them and creating database records.

* **Automated Verification Tests (`Phase7UploadAndValidationTest.java`)**:
  - Validates size limits and extension allow-lists.
  - Verifies path traversal sanitization.
  - Proves staging, MD5 calculation, and database record creation: 1 `backup_files` row + 2 `sync_jobs` rows with status `PENDING`.
  - Proves `LocalFolderWatcher` ingestion.
  - Proves failure paths (rejection of oversized and disallowed files).

---

## 2. Core Concepts & MERN Comparison

| Concept | MERN World (Node / Express / Multer) | Java EE (Jakarta Servlets / Part) | Plain English Explanation |
| :--- | :--- | :--- | :--- |
| **Multipart Parsing** | `multer({ dest: 'staging/' })` | `@MultipartConfig` on Servlet | HTTP file uploads are encoded as multipart MIME streams. The servlet engine unpacks incoming parts and provides an `InputStream`. |
| **Path Traversal Protection** | `path.basename(originalName)` | `Paths.get(submitted).getFileName().toString()` | Strips directory path components to prevent attackers from overwriting arbitrary server system files. |
| **Atomic Claiming** | `findOneAndUpdate({ status: 'PENDING' }, { $set: { status: 'SYNCING' } })` | `UPDATE sync_jobs SET status='SYNCING' WHERE job_id=? AND status='PENDING'` | Conditional update prevents race conditions when multiple worker threads poll for work simultaneously. |
| **Filesystem Watching** | `chokidar.watch(folder)` | `java.nio.file.WatchService` | Hooking into the OS file-system kernel event loop to react when new files are saved on disk without busy polling. |

---

## 3. Acceptance Criteria & Proof
* **Criteria: Rows appear in MySQL; bad files are rejected with a friendly message**
  - **Result**: PASSED. Verified rows created in `backup_files` and 2 `sync_jobs` (`B2` and `GOOGLE_DRIVE`) with status `PENDING`.
* **Criteria: Disallowed / oversized files rejected with friendly messages**
  - **Result**: PASSED. `FileTooLargeException` and `DisallowedFileTypeException` thrown with descriptive user-facing explanations.
* **Total Project Test Suite**: **29/29 tests passed (`BUILD SUCCESS`)**.

