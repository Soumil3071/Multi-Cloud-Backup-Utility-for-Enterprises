package edu.cool.backup.dao;

import edu.cool.backup.model.SyncJob;
import edu.cool.backup.model.SyncJob.SyncStatus;
import edu.cool.backup.util.DbConnectionManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Data Access Object for sync_jobs table.
 * Implements atomic claiming (Section 9.4) to guarantee no double-processing across threads.
 * MERN equivalent: SyncJob Mongoose model and atomic findOneAndUpdate.
 */
public class SyncJobDAO {

    private static final Logger log = LoggerFactory.getLogger(SyncJobDAO.class);

    /**
     * Creates a new pending sync job for a specific file and cloud provider.
     */
    public SyncJob createJob(int fileId, String provider) throws SQLException {
        String sql = "INSERT INTO sync_jobs (file_id, provider, status) VALUES (?, ?, 'PENDING') " +
                "ON DUPLICATE KEY UPDATE status='PENDING', attempts=0, last_error=NULL";

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setInt(1, fileId);
            ps.setString(2, provider);
            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {
                int jobId = rs.next() ? rs.getInt(1) : 0;
                log.info("Created sync_job for file #{} on provider '{}' (Job #{})", fileId, provider, jobId);
                return new SyncJob(jobId, fileId, provider, SyncStatus.PENDING, null, 0, null, null, null);
            }
        }
    }

    /**
     * Retrieves all sync jobs for a specific file (always 2 jobs: B2 and GOOGLE_DRIVE).
     */
    public List<SyncJob> findByFileId(int fileId) throws SQLException {
        try (Connection conn = DbConnectionManager.getConnection()) {
            return findByFileId(conn, fileId);
        }
    }

    public List<SyncJob> findByFileId(Connection conn, int fileId) throws SQLException {
        String sql = "SELECT job_id, file_id, provider, status, remote_id, attempts, last_error, started_at, last_synced_at " +
                "FROM sync_jobs WHERE file_id = ?";

        List<SyncJob> jobs = new ArrayList<>();

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, fileId);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    jobs.add(mapRow(rs));
                }
            }
        }
        return jobs;
    }

    /**
     * Retrieves a specific sync job by primary key.
     */
    public Optional<SyncJob> findById(int jobId) throws SQLException {
        String sql = "SELECT job_id, file_id, provider, status, remote_id, attempts, last_error, started_at, last_synced_at " +
                "FROM sync_jobs WHERE job_id = ?";

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, jobId);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Checks if all jobs for a given file have reached SUCCESS status.
     * Only when this returns true can the local staging copy be safely deleted.
     */
    public boolean allSucceeded(int fileId) throws SQLException {
        String sql = "SELECT COUNT(*) AS total, " +
                "SUM(CASE WHEN status = 'SUCCESS' THEN 1 ELSE 0 END) AS successes " +
                "FROM sync_jobs WHERE file_id = ?";

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, fileId);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    int total = rs.getInt("total");
                    int successes = rs.getInt("successes");
                    return total > 0 && total == successes;
                }
            }
        }
        return false;
    }

    /**
     * Retrieves only SUCCESS sync jobs for a file (used by RestoreService).
     */
    public List<SyncJob> successfulJobs(int fileId) throws SQLException {
        String sql = "SELECT job_id, file_id, provider, status, remote_id, attempts, last_error, started_at, last_synced_at " +
                "FROM sync_jobs WHERE file_id = ? AND status = 'SUCCESS'";

        List<SyncJob> jobs = new ArrayList<>();

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, fileId);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    jobs.add(mapRow(rs));
                }
            }
        }
        return jobs;
    }

    /**
     * Atomically claims a PENDING job for processing (Section 9.4).
     * Returns true ONLY if this thread was the one that transitioned the row from PENDING to SYNCING.
     */
    public boolean claimJob(int jobId) throws SQLException {
        String sql = "UPDATE sync_jobs SET status='SYNCING', started_at=NOW() " +
                "WHERE job_id=? AND status='PENDING'";

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, jobId);
            return ps.executeUpdate() == 1;
        }
    }

    /**
     * Finds up to 'limit' PENDING job IDs.
     */
    public List<Integer> findPendingJobIds(int limit) throws SQLException {
        String sql = "SELECT job_id FROM sync_jobs WHERE status='PENDING' " +
                "AND NOT EXISTS (SELECT 1 FROM backup_removals WHERE backup_removals.file_id = sync_jobs.file_id) " +
                "ORDER BY job_id ASC LIMIT ?";
        List<Integer> ids = new ArrayList<>();

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, limit);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getInt("job_id"));
                }
            }
        }
        return ids;
    }

    /**
     * Marks a job as SYNCING and records start timestamp.
     */
    public void markSyncing(int fileId, String provider) throws SQLException {
        String sql = "UPDATE sync_jobs SET status='SYNCING', started_at=NOW() " +
                "WHERE file_id=? AND provider=?";

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, fileId);
            ps.setString(2, provider);
            ps.executeUpdate();
        }
    }

    /**
     * Marks a job as SUCCESS, recording the provider's remote object ID.
     */
    public void markSuccess(int fileId, String provider, String remoteId) throws SQLException {
        String sql = "UPDATE sync_jobs SET status='SUCCESS', remote_id=?, last_synced_at=NOW(), last_error=NULL " +
                "WHERE file_id=? AND provider=?";

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, remoteId);
            ps.setInt(2, fileId);
            ps.setString(3, provider);
            ps.executeUpdate();
            log.info("Marked SUCCESS for file #{} on provider '{}' (Remote ID: {})", fileId, provider, remoteId);
        }
    }

    /**
     * Records a failure attempt error message and increments attempts counter.
     */
    public void recordError(int fileId, String provider, String errorMessage) throws SQLException {
        String truncatedError = (errorMessage != null && errorMessage.length() > 500)
                ? errorMessage.substring(0, 497) + "..."
                : errorMessage;

        String sql = "UPDATE sync_jobs SET attempts = attempts + 1, last_error = ? " +
                "WHERE file_id=? AND provider=?";

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, truncatedError);
            ps.setInt(2, fileId);
            ps.setString(3, provider);
            ps.executeUpdate();
        }
    }

    /**
     * Marks a job as FAILED once maximum retry attempts have been exhausted.
     */
    public void markFailed(int fileId, String provider) throws SQLException {
        String sql = "UPDATE sync_jobs SET status='FAILED' WHERE file_id=? AND provider=?";

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, fileId);
            ps.setString(2, provider);
            ps.executeUpdate();
            log.warn("Marked FAILED for file #{} on provider '{}'", fileId, provider);
        }
    }

    /**
     * Resets a FAILED or stuck job back to PENDING for retry.
     */
    public boolean resetJobForManualRetry(int jobId) throws SQLException {
        String sql = "UPDATE sync_jobs SET status='PENDING', attempts=0, last_error=NULL, started_at=NULL " +
                "WHERE job_id=? AND status='FAILED' " +
                "AND NOT EXISTS (SELECT 1 FROM backup_removals WHERE backup_removals.file_id = sync_jobs.file_id)";

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, jobId);
            return ps.executeUpdate() == 1;
        }
    }

    /**
     * Resets jobs stuck in SYNCING for longer than the timeout back to PENDING (Watchdog self-healing).
     */
    public int resetStuckJobs(int timeoutSeconds) throws SQLException {
        String sql = "UPDATE sync_jobs SET status='PENDING', started_at=NULL " +
                "WHERE status='SYNCING' AND started_at < NOW() - INTERVAL ? SECOND";

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, timeoutSeconds);
            int count = ps.executeUpdate();
            if (count > 0) {
                log.warn("Watchdog self-healed {} stuck jobs back to PENDING", count);
            }
            return count;
        }
    }

    private SyncJob mapRow(ResultSet rs) throws SQLException {
        return new SyncJob(
                rs.getInt("job_id"),
                rs.getInt("file_id"),
                rs.getString("provider"),
                SyncStatus.valueOf(rs.getString("status")),
                rs.getString("remote_id"),
                rs.getInt("attempts"),
                rs.getString("last_error"),
                rs.getTimestamp("started_at"),
                rs.getTimestamp("last_synced_at")
        );
    }
}

