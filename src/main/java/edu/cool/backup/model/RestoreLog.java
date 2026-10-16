package edu.cool.backup.model;

import java.sql.Timestamp;

/**
 * Immutable domain record representing an audit entry in the restore_log table.
 * Records every disaster recovery attempt, the cloud provider used, success/failure outcome,
 * and whether automatic fallback to the secondary provider was triggered.
 *
 * MERN equivalent: RestoreLog Mongoose document.
 */
public record RestoreLog(
        int restoreId,
        int fileId,
        String provider,
        RestoreOutcome outcome,
        String detail,
        boolean usedFallback,
        Timestamp loggedAt
) {
    public enum RestoreOutcome {
        SUCCESS,
        FAILED
    }
}

