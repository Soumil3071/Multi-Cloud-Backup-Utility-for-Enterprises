package edu.cool.backup.model;

import java.io.File;
import java.io.Serializable;
import java.sql.Timestamp;

/**
 * Model representing a logical backup file record.
 * Raw file bytes are kept out of MySQL; only metadata is stored here.
 * MERN equivalent: BackupFile Mongoose schema.
 */
public record BackupFile(
        int fileId,
        int userId,
        String originalName,
        String storedName,
        long sizeBytes,
        String md5Hex,
        String stagingPath,
        Timestamp createdAt
) implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * Checks if the temporary staging copy is still present on local disk.
     */
    public boolean hasStagingCopy() {
        if (stagingPath == null || stagingPath.isBlank()) {
            return false;
        }
        File f = new File(stagingPath);
        return f.exists() && f.isFile();
    }

    /**
     * Deletes the physical local staging copy once both providers have succeeded.
     */
    public boolean deleteStagingCopy() {
        if (stagingPath != null && !stagingPath.isBlank()) {
            File f = new File(stagingPath);
            if (f.exists()) {
                return f.delete();
            }
        }
        return false;
    }
}

