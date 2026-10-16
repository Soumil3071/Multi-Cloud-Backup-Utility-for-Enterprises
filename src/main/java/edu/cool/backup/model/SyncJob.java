package edu.cool.backup.model;

import java.io.Serializable;
import java.sql.Timestamp;

/**
 * Model representing a synchronization job for one file on one provider.
 * Each backup file always has exactly two sync jobs: one for 'B2' and one for 'GOOGLE_DRIVE'.
 * MERN equivalent: SyncJob subdocument / schema.
 */
public record SyncJob(
        int jobId,
        int fileId,
        String provider,
        SyncStatus status,
        String remoteId,
        int attempts,
        String lastError,
        Timestamp startedAt,
        Timestamp lastSyncedAt
) implements Serializable {

    private static final long serialVersionUID = 1L;

    public enum SyncStatus {
        PENDING,
        SYNCING,
        SUCCESS,
        FAILED
    }
}

