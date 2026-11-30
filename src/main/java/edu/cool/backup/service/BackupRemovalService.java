package edu.cool.backup.service;

import edu.cool.backup.dao.BackupFileDAO;
import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.exception.ProviderSyncException;
import edu.cool.backup.model.BackupFile;
import edu.cool.backup.model.SyncJob;
import edu.cool.backup.provider.CloudProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

public class BackupRemovalService {
    private static final Logger log = LoggerFactory.getLogger(BackupRemovalService.class);

    public enum Result { REMOVED, NOT_FOUND, BUSY, INCOMPLETE }

    private final BackupFileDAO files;
    private final SyncJobDAO jobs;
    private final Map<String, CloudProvider> providers;
    private final Path stagingDirectory;

    public BackupRemovalService(BackupFileDAO files, SyncJobDAO jobs,
                                Map<String, CloudProvider> providers, Path stagingDirectory) {
        this.files = files;
        this.jobs = jobs;
        this.providers = Map.copyOf(providers);
        this.stagingDirectory = stagingDirectory.toAbsolutePath().normalize();
    }

    public Result remove(int userId, int fileId) throws SQLException {
        if (files.findById(fileId).filter(file -> file.userId() == userId).isEmpty()) {
            return Result.NOT_FOUND;
        }
        return files.tryWithFileLock(fileId, conn -> removeLocked(conn, userId, fileId)).orElse(Result.BUSY);
    }

    private Result removeLocked(Connection conn, int userId, int fileId) throws SQLException {
        BackupFile file = files.findById(conn, fileId).filter(backup -> backup.userId() == userId).orElse(null);
        if (file == null) return Result.NOT_FOUND;

        List<SyncJob> fileJobs = jobs.findByFileId(conn, fileId);
        Path stagedCopy = stagingDirectory.resolve(file.storedName()).normalize();
        if (!stagingDirectory.equals(stagedCopy.getParent()) ||
                !file.storedName().equals(stagedCopy.getFileName().toString())) {
            log.error("Invalid stored name on backup #{}", fileId);
            return Result.INCOMPLETE;
        }
        for (SyncJob job : fileJobs) {
            if (!providers.containsKey(job.provider()) && mayHaveCloudCopy(job)) {
                log.warn("Cannot remove backup #{} because {} is unavailable", fileId, job.provider());
                return Result.INCOMPLETE;
            }
        }

        // Persist before deleting anything. A failed request or restart leaves the row available
        // for another removal attempt and prevents background synchronization from recreating copies.
        files.beginRemoval(conn, fileId);
        try {
            for (SyncJob job : fileJobs) {
                CloudProvider provider = providers.get(job.provider());
                if (provider != null) {
                    provider.deleteBackup(file.storedName(), job.remoteId());
                }
            }
            if (Files.isDirectory(stagedCopy, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Expected a file in the staging directory");
            }
            Files.deleteIfExists(stagedCopy);
        } catch (ProviderSyncException | IOException e) {
            log.warn("Backup #{} removal incomplete", fileId, e);
            return Result.INCOMPLETE;
        }

        files.delete(conn, fileId);
        return Result.REMOVED;
    }

    private boolean mayHaveCloudCopy(SyncJob job) {
        return job.remoteId() != null || job.attempts() > 0 || job.lastSyncedAt() != null
                || job.status() == SyncJob.SyncStatus.SYNCING || job.status() == SyncJob.SyncStatus.SUCCESS;
    }
}
