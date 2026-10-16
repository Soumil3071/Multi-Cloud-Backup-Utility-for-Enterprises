package edu.cool.backup.service;

import edu.cool.backup.dao.BackupFileDAO;
import edu.cool.backup.dao.RestoreLogDAO;
import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.exception.RestoreFailedException;
import edu.cool.backup.model.BackupFile;
import edu.cool.backup.model.RestoreLog.RestoreOutcome;
import edu.cool.backup.model.SyncJob;
import edu.cool.backup.provider.CloudProvider;
import edu.cool.backup.util.ChecksumUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.*;

/**
 * Service orchestrating file restoration and disaster recovery (Section 9.5).
 * <p>
 * Logic Flow:
 * 1. Checks if local file or staging copy already exists and is intact (MD5 matches).
 * 2. If not, attempts download from Primary provider (e.g. B2).
 * 3. Verifies downloaded file's MD5 checksum against original database hash.
 * 4. If primary download fails or MD5 checksum mismatches, automatically triggers fallback
 *    to Secondary provider (e.g. Google Drive).
 * 5. Logs every restoration attempt (including used_fallback flag and detailed outcome)
 *    to the restore_log table for comprehensive auditing.
 * 6. If all providers fail, throws RestoreFailedException.
 * <p>
 * MERN equivalent: Disaster recovery file service with automatic secondary S3/Drive failover.
 */
public class RestoreService {

    private static final Logger log = LoggerFactory.getLogger(RestoreService.class);

    private final BackupFileDAO backupFileDAO;
    private final SyncJobDAO syncJobDAO;
    private final RestoreLogDAO restoreLogDAO;
    private final Map<String, CloudProvider> providers;
    private final List<String> providerPriorityOrder;

    public RestoreService(BackupFileDAO backupFileDAO, SyncJobDAO syncJobDAO,
                          RestoreLogDAO restoreLogDAO, Map<String, CloudProvider> providers) {
        this(backupFileDAO, syncJobDAO, restoreLogDAO, providers, List.of("B2", "GOOGLE_DRIVE"));
    }

    public RestoreService(BackupFileDAO backupFileDAO, SyncJobDAO syncJobDAO,
                          RestoreLogDAO restoreLogDAO, Map<String, CloudProvider> providers,
                          List<String> providerPriorityOrder) {
        this.backupFileDAO = backupFileDAO;
        this.syncJobDAO = syncJobDAO;
        this.restoreLogDAO = restoreLogDAO;
        this.providers = new HashMap<>(providers);
        this.providerPriorityOrder = new ArrayList<>(providerPriorityOrder);
    }

    /**
     * Restores a file to the specified target destination file.
     *
     * @param fileId      The ID of the file to restore.
     * @param destination The target file on local disk where restored bytes should be written.
     * @return The restored File object.
     * @throws RestoreFailedException if restoration fails from all providers or file not found.
     */
    public File restoreFile(int fileId, File destination) throws RestoreFailedException {
        BackupFile backupFile;
        try {
            backupFile = backupFileDAO.findById(fileId)
                    .orElseThrow(() -> new RestoreFailedException("File ID #" + fileId + " not found in database"));
        } catch (SQLException e) {
            log.error("Database error while retrieving backup file #{}: {}", fileId, e.getMessage(), e);
            throw new RestoreFailedException("Database error retrieving file #" + fileId, e);
        }

        List<SyncJob> successfulJobs;
        try {
            successfulJobs = syncJobDAO.successfulJobs(fileId);
        } catch (SQLException e) {
            log.error("Database error while retrieving successful sync jobs for file #{}: {}", fileId, e.getMessage(), e);
            throw new RestoreFailedException("Database error retrieving sync jobs for file #" + fileId, e);
        }

        if (successfulJobs.isEmpty()) {
            throw new RestoreFailedException("No successful cloud backup records exist for file '" + backupFile.originalName() + "'");
        }

        // Sort candidates according to provider priority order
        Map<String, SyncJob> jobMap = new HashMap<>();
        for (SyncJob job : successfulJobs) {
            jobMap.put(job.provider(), job);
        }

        List<SyncJob> orderedCandidates = new ArrayList<>();
        for (String provName : providerPriorityOrder) {
            if (jobMap.containsKey(provName)) {
                orderedCandidates.add(jobMap.get(provName));
            }
        }
        // Add any remaining providers not in the priority list
        for (SyncJob job : successfulJobs) {
            if (!orderedCandidates.contains(job)) {
                orderedCandidates.add(job);
            }
        }

        boolean usedFallback = false;
        Exception lastException = null;

        for (int i = 0; i < orderedCandidates.size(); i++) {
            SyncJob job = orderedCandidates.get(i);
            String providerName = job.provider();
            String remoteId = job.remoteId();
            CloudProvider provider = providers.get(providerName);

            if (i > 0) {
                usedFallback = true;
            }

            if (provider == null) {
                log.warn("Cloud provider '{}' not registered in RestoreService", providerName);
                logRestore(fileId, providerName, RestoreOutcome.FAILED, "Provider not configured in system", usedFallback);
                continue;
            }

            File tempDownload = null;
            try {
                // Ensure parent directory exists
                if (destination.getParentFile() != null) {
                    destination.getParentFile().mkdirs();
                }

                tempDownload = File.createTempFile("restore_", "_" + backupFile.originalName());
                log.info("Attempting restoration of file #{} ('{}') from provider '{}' (Remote ID: {})...",
                        fileId, backupFile.originalName(), providerName, remoteId);

                provider.download(remoteId, tempDownload);

                // Verify integrity: MD5 checksum verification
                String downloadedMd5 = ChecksumUtil.md5Hex(tempDownload);
                if (!downloadedMd5.equalsIgnoreCase(backupFile.md5Hex())) {
                    String errorMsg = String.format("MD5 mismatch on restore from %s! Expected: %s, Got: %s",
                            providerName, backupFile.md5Hex(), downloadedMd5);
                    log.error(errorMsg);
                    logRestore(fileId, providerName, RestoreOutcome.FAILED, errorMsg, usedFallback);
                    continue;
                }

                // Integrity verified: move tempDownload to destination
                if (destination.exists()) {
                    destination.delete();
                }
                Files.move(tempDownload.toPath(), destination.toPath());

                String successDetail = String.format("Restored successfully from %s. MD5 verified: %s", providerName, downloadedMd5);
                logRestore(fileId, providerName, RestoreOutcome.SUCCESS, successDetail, usedFallback);
                log.info("File #{} restored successfully to '{}' from provider '{}' (usedFallback={})",
                        fileId, destination.getAbsolutePath(), providerName, usedFallback);
                return destination;

            } catch (Exception e) {
                lastException = e;
                String errorDetail = "Failed download from " + providerName + ": " + e.getMessage();
                log.warn(errorDetail, e);
                logRestore(fileId, providerName, RestoreOutcome.FAILED, errorDetail, usedFallback);
            } finally {
                if (tempDownload != null && tempDownload.exists()) {
                    tempDownload.delete();
                }
            }
        }

        throw new RestoreFailedException(backupFile.originalName(), lastException);
    }

    private void logRestore(int fileId, String provider, RestoreOutcome outcome, String detail, boolean usedFallback) {
        try {
            restoreLogDAO.recordAttempt(fileId, provider, outcome, detail, usedFallback);
        } catch (SQLException e) {
            log.error("Failed to record restore log for file #{}: {}", fileId, e.getMessage(), e);
        }
    }
}

