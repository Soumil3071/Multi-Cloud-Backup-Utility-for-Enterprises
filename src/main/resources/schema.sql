-- ===================================================================
-- Multi-Cloud Backup & Disaster Recovery Tool Database Schema
-- Section 7: Database design (full SQL)
-- ===================================================================

CREATE DATABASE IF NOT EXISTS multicloud_backup CHARACTER SET utf8mb4;
USE multicloud_backup;

-- 1. Users Table (Stores user credentials; password hashes only)
CREATE TABLE IF NOT EXISTS users (
    user_id INT AUTO_INCREMENT PRIMARY KEY,
    full_name VARCHAR(100) NOT NULL,
    email VARCHAR(150) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- 2. Watched Folders Table (Local directories monitored by WatchService)
CREATE TABLE IF NOT EXISTS watched_folders (
    folder_id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    folder_path VARCHAR(500) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

-- 3. Backup Files Table (Metadata and checksums; raw file bytes never stored here)
CREATE TABLE IF NOT EXISTS backup_files (
    file_id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    original_name VARCHAR(255) NOT NULL,
    stored_name VARCHAR(300) NOT NULL,
    size_bytes BIGINT NOT NULL,
    md5_hex CHAR(32) NOT NULL,
    staging_path VARCHAR(500) NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

-- 4. Sync Jobs Table (Per-provider synchronization status)
CREATE TABLE IF NOT EXISTS sync_jobs (
    job_id INT AUTO_INCREMENT PRIMARY KEY,
    file_id INT NOT NULL,
    provider VARCHAR(30) NOT NULL,
    status ENUM('PENDING','SYNCING','SUCCESS','FAILED') NOT NULL DEFAULT 'PENDING',
    remote_id VARCHAR(500) NULL,
    attempts INT NOT NULL DEFAULT 0,
    last_error VARCHAR(500) NULL,
    started_at TIMESTAMP NULL,
    last_synced_at TIMESTAMP NULL,
    UNIQUE KEY uq_file_provider (file_id, provider),
    FOREIGN KEY (file_id) REFERENCES backup_files(file_id) ON DELETE CASCADE
);

-- 5. Restore Log Table (Audit trail of disaster recovery attempts and fallbacks)
CREATE TABLE IF NOT EXISTS restore_log (
    restore_id INT AUTO_INCREMENT PRIMARY KEY,
    file_id INT NOT NULL,
    provider VARCHAR(30) NOT NULL,
    outcome ENUM('SUCCESS','FAILED') NOT NULL,
    detail VARCHAR(500) NULL,
    used_fallback BOOLEAN NOT NULL DEFAULT FALSE,
    logged_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (file_id) REFERENCES backup_files(file_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS backup_removals (
    file_id INT PRIMARY KEY,
    FOREIGN KEY (file_id) REFERENCES backup_files(file_id) ON DELETE CASCADE
);

-- Indexes for performance
CREATE INDEX idx_files_user ON backup_files(user_id);
CREATE INDEX idx_jobs_status ON sync_jobs(status, started_at);

