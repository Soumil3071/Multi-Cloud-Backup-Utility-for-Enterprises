package edu.cool.backup.dao;

import edu.cool.backup.model.BackupFile;
import edu.cool.backup.util.DbConnectionManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Data Access Object for backup_files metadata.
 * MERN equivalent: BackupFile Mongoose model queries.
 */
public class BackupFileDAO {

    private static final Logger log = LoggerFactory.getLogger(BackupFileDAO.class);

    /**
     * Inserts a new backup file record and returns the persisted entity with generated file_id.
     */
    public BackupFile insert(int userId, String originalName, String storedName,
                             long sizeBytes, String md5Hex, String stagingPath) throws SQLException {

        String sql = "INSERT INTO backup_files (user_id, original_name, stored_name, size_bytes, md5_hex, staging_path) " +
                "VALUES (?, ?, ?, ?, ?, ?)";

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setInt(1, userId);
            ps.setString(2, originalName);
            ps.setString(3, storedName);
            ps.setLong(4, sizeBytes);
            ps.setString(5, md5Hex);
            ps.setString(6, stagingPath);

            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    int fileId = rs.getInt(1);
                    log.info("Inserted backup_files record #{} for user #{} ('{}')", fileId, userId, originalName);
                    return new BackupFile(fileId, userId, originalName, storedName, sizeBytes, md5Hex, stagingPath,
                            new Timestamp(System.currentTimeMillis()));
                } else {
                    throw new SQLException("Failed to retrieve generated file_id.");
                }
            }
        }
    }

    /**
     * Retrieves a backup file record by primary key ID.
     */
    public Optional<BackupFile> findById(int fileId) throws SQLException {
        try (Connection conn = DbConnectionManager.getConnection()) {
            return findById(conn, fileId);
        }
    }

    public Optional<BackupFile> findById(Connection conn, int fileId) throws SQLException {
        String sql = "SELECT file_id, user_id, original_name, stored_name, size_bytes, md5_hex, staging_path, created_at " +
                "FROM backup_files WHERE file_id = ?";

        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, fileId);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Retrieves all backup files belonging to a specific user (for dashboard display).
     * Section 15 rule: Users can only see their own files.
     */
    public List<BackupFile> findByUserId(int userId) throws SQLException {
        String sql = "SELECT file_id, user_id, original_name, stored_name, size_bytes, md5_hex, staging_path, created_at " +
                "FROM backup_files WHERE user_id = ? ORDER BY created_at DESC";

        List<BackupFile> files = new ArrayList<>();

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, userId);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    files.add(mapRow(rs));
                }
            }
        }
        return files;
    }

    /**
     * Clears staging_path (sets to NULL) once both providers have succeeded.
     */
    public void clearStagingPath(int fileId) throws SQLException {
        String sql = "UPDATE backup_files SET staging_path = NULL WHERE file_id = ?";

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, fileId);
            ps.executeUpdate();
            log.info("Cleared staging_path for backup file #{}", fileId);
        }
    }

    /**
     * Deletes a backup file record (cascading deletes sync_jobs and restore_log).
     */
    public void delete(int fileId) throws SQLException {
        try (Connection conn = DbConnectionManager.getConnection()) {
            delete(conn, fileId);
        }
    }

    public void delete(Connection conn, int fileId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM backup_files WHERE file_id = ?")) {
            ps.setInt(1, fileId);
            ps.executeUpdate();
            log.info("Deleted backup file #{}", fileId);
        }
    }

    public Set<Integer> findRemovalIds(int userId) throws SQLException {
        String sql = "SELECT r.file_id FROM backup_removals r JOIN backup_files f ON r.file_id = f.file_id WHERE f.user_id = ?";
        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                Set<Integer> ids = new HashSet<>();
                while (rs.next()) ids.add(rs.getInt(1));
                return ids;
            }
        }
    }

    public boolean isRemovalPending(Connection conn, int fileId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM backup_removals WHERE file_id = ?")) {
            ps.setInt(1, fileId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public boolean isRemovalPending(int fileId) throws SQLException {
        try (Connection conn = DbConnectionManager.getConnection()) {
            return isRemovalPending(conn, fileId);
        }
    }

    public void beginRemoval(Connection conn, int fileId) throws SQLException {
        String sql = "INSERT INTO backup_removals (file_id) VALUES (?) ON DUPLICATE KEY UPDATE file_id = file_id";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, fileId);
            ps.executeUpdate();
        }
    }

    @FunctionalInterface
    public interface LockedOperation<T> {
        T run(Connection conn) throws SQLException;
    }

    /**
     * Serializes cloud uploads and removal for one file across workers and app instances.
     * The connection stays open until the cloud operation finishes because MySQL owns the lock.
     */
    public <T> Optional<T> tryWithFileLock(int fileId, LockedOperation<T> operation) throws SQLException {
        try (Connection conn = DbConnectionManager.getConnection()) {
            if (!fileLockQuery(conn, "SELECT GET_LOCK(SHA2(CONCAT(DATABASE(), ':cloudvault:', ?), 256), 0)", fileId)) {
                return Optional.empty();
            }
            try {
                return Optional.of(operation.run(conn));
            } finally {
                try {
                    if (!fileLockQuery(conn, "SELECT RELEASE_LOCK(SHA2(CONCAT(DATABASE(), ':cloudvault:', ?), 256))", fileId)) {
                        throw new SQLException("Could not release the backup file lock");
                    }
                } catch (SQLException e) {
                    conn.abort(Runnable::run);
                    throw e;
                }
            }
        }
    }

    private boolean fileLockQuery(Connection conn, String sql, int fileId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, fileId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) == 1;
            }
        }
    }

    private BackupFile mapRow(ResultSet rs) throws SQLException {
        return new BackupFile(
                rs.getInt("file_id"),
                rs.getInt("user_id"),
                rs.getString("original_name"),
                rs.getString("stored_name"),
                rs.getLong("size_bytes"),
                rs.getString("md5_hex"),
                rs.getString("staging_path"),
                rs.getTimestamp("created_at")
        );
    }
}

