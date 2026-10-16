package edu.cool.backup.dao;

import edu.cool.backup.model.RestoreLog;
import edu.cool.backup.model.RestoreLog.RestoreOutcome;
import edu.cool.backup.util.DbConnectionManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * Data Access Object for the restore_log table.
 * Implements auditing for disaster recovery downloads and provider fallbacks (Section 9.5).
 *
 * MERN equivalent: RestoreLog Mongoose Model / Audit repository.
 */
public class RestoreLogDAO {

    private static final Logger log = LoggerFactory.getLogger(RestoreLogDAO.class);

    /**
     * Records an audit log entry for a file restoration attempt.
     */
    public RestoreLog recordAttempt(int fileId, String provider, RestoreOutcome outcome,
                                   String detail, boolean usedFallback) throws SQLException {
        String sql = "INSERT INTO restore_log (file_id, provider, outcome, detail, used_fallback) " +
                "VALUES (?, ?, ?, ?, ?)";

        String truncatedDetail = (detail != null && detail.length() > 500)
                ? detail.substring(0, 497) + "..."
                : detail;

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setInt(1, fileId);
            ps.setString(2, provider);
            ps.setString(3, outcome.name());
            ps.setString(4, truncatedDetail);
            ps.setBoolean(5, usedFallback);
            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {
                int id = rs.next() ? rs.getInt(1) : 0;
                log.info("Logged restore event #{} for file #{}: outcome={}, provider={}, fallback={}",
                        id, fileId, outcome, provider, usedFallback);
                return new RestoreLog(id, fileId, provider, outcome, truncatedDetail, usedFallback,
                        new Timestamp(System.currentTimeMillis()));
            }
        }
    }

    /**
     * Retrieves all restoration audit events for a given file.
     */
    public List<RestoreLog> findByFileId(int fileId) throws SQLException {
        String sql = "SELECT restore_id, file_id, provider, outcome, detail, used_fallback, logged_at " +
                "FROM restore_log WHERE file_id = ? ORDER BY restore_id DESC";

        List<RestoreLog> logs = new ArrayList<>();
        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, fileId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    logs.add(mapRow(rs));
                }
            }
        }
        return logs;
    }

    private RestoreLog mapRow(ResultSet rs) throws SQLException {
        return new RestoreLog(
                rs.getInt("restore_id"),
                rs.getInt("file_id"),
                rs.getString("provider"),
                RestoreOutcome.valueOf(rs.getString("outcome")),
                rs.getString("detail"),
                rs.getBoolean("used_fallback"),
                rs.getTimestamp("logged_at")
        );
    }
}
