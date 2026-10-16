# Phase 2 Summary: Database Schema & HikariCP Connection Pool

## 1. What Was Built
* **Database Schema Script (`src/main/resources/schema.sql`)**:
  - Contains the complete DDL from Section 7 of the project brief.
  - Creates the `multicloud_backup` database with `utf8mb4` character set.
  - Creates all 5 required relational tables:
    1. `users`: Stores registered users (`user_id`, `full_name`, `email` UNIQUE, `password_hash`, `created_at`).
    2. `watched_folders`: Stores local directory paths monitored for automatic backups (`folder_id`, `user_id`, `folder_path`, `is_active`).
    3. `backup_files`: Stores file metadata (`file_id`, `user_id`, `original_name`, `stored_name`, `size_bytes`, `md5_hex`, `staging_path`, `created_at`). Raw file bytes are never stored here.
    4. `sync_jobs`: Tracks per-file, per-provider sync jobs (`job_id`, `file_id`, `provider`, `status` ENUM, `remote_id`, `attempts`, `last_error`, `started_at`, `last_synced_at`) with unique constraint `(file_id, provider)`.
    5. `restore_log`: Audit trail for disaster recovery downloads (`restore_id`, `file_id`, `provider`, `outcome` ENUM, `detail`, `used_fallback`, `logged_at`).
  - Creates query optimization indexes: `idx_files_user` on `backup_files(user_id)` and `idx_jobs_status` on `sync_jobs(status, started_at)`.

* **Connection Pool Manager (`DbConnectionManager.java`)**:
  - Implements the HikariCP connection pool configured through `ConfigLoader`.
  - Configures pool size (`maximumPoolSize = 10`, `minimumIdle = 2`), timeouts, and MySQL driver optimizations (`cachePrepStmts`, `prepStmtCacheSize`, `useServerPrepStmts`).
  - Provides thread-safe connection checkout (`getConnection()`), automated idempotent schema execution (`initSchema()`), and graceful pool shutdown (`shutdown()`).

* **Automated Verification Test Suite (`Phase2DatabaseTest.java`)**:
  - Verifies connection acquisition from the HikariCP pool.
  - Queries `information_schema.tables` to assert all five tables exist in MySQL.
  - Verifies **failure paths** (Rule 7): proves that invalid database credentials or unreachable database hosts throw actionable exceptions without hanging or failing silently.

---

## 2. How It Works
1. **Connection Lifecycle**:
   ```
   [Servlet / DAO / Service]
        |
        v
   DbConnectionManager.getConnection()
        |
        v
   HikariCP Pool (reuses pre-authenticated open connections)
        |
        v
   MySQL 8.0 Server
        |
        v
   Connection returned to pool upon conn.close() (via try-with-resources)
   ```
2. **Schema Initializer**:
   - `DbConnectionManager.initSchema()` reads `schema.sql` from the classpath, strips comment lines, executes each statement, and handles duplicate index warnings (error code 1061) idempotently.
3. **Container Infrastructure**:
   - MySQL 8.0 community server runs locally in Docker (`mysql-backup`), mapped to port `3306`, with `root:root` credentials and pre-created database `multicloud_backup`.

---

## 3. Core Concepts & MERN Comparison

| Concept | MERN World (MongoDB / Mongoose) | Java Enterprise (MySQL / JDBC / HikariCP) | Plain English Explanation |
| :--- | :--- | :--- | :--- |
| **Connection Pool** | Mongoose connection pool (`mongoose.connect(URI)`) | `HikariCP` (`HikariDataSource`) | Creating a new TCP connection and performing SSL/auth handshakes with the database is slow (~100ms). A connection pool maintains an active queue of ready connections. When code finishes with a connection, it returns it to the pool instead of closing it. |
| **Data Schema** | Mongoose `Schema` (`new mongoose.Schema(...)`) | SQL Tables (`CREATE TABLE ...`) | In MongoDB, schema validation happens in Node application code. In relational MySQL, the database enforces types, non-nullability, foreign key cascades, and unique constraints at the database engine level. |
| **Data Integrity & Cascading** | Application-level middleware (`pre('remove')`) | `FOREIGN KEY ... ON DELETE CASCADE` | When a user or file is deleted, MySQL automatically deletes all related sync jobs and restore logs atomically. |
| **Query Injection Prevention** | Mongoose query sanitization | JDBC `PreparedStatement` with `?` bind parameters | Prevents SQL injection by keeping query structure strictly separate from dynamic user data. |

---

## 4. Acceptance Criteria & Proof
* **Criteria: All five tables listed back from MySQL**
  - **Result**: PASSED.
  - **Live Verification**: `Found tables in multicloud_backup: [backup_files, watched_folders, restore_log, users, sync_jobs]`
* **Criteria: Failure path tested**
  - **Result**: PASSED. Connection failure with invalid credentials and unreachable host tested and verified.
* **Full Test Suite**: 8/8 tests passed (`BUILD SUCCESS`).

