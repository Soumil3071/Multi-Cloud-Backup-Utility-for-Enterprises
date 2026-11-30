package edu.cool.backup;

import edu.cool.backup.dao.BackupFileDAO;
import edu.cool.backup.dao.RestoreLogDAO;
import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.dao.UserDAO;
import edu.cool.backup.exception.ProviderSyncException;
import edu.cool.backup.model.BackupFile;
import edu.cool.backup.model.RestoreLog.RestoreOutcome;
import edu.cool.backup.provider.CloudProvider;
import edu.cool.backup.service.BackupRemovalService;
import edu.cool.backup.service.BackupRemovalService.Result;
import edu.cool.backup.util.DbConnectionManager;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BackupRemovalTest {
    private final BackupFileDAO files = new BackupFileDAO();
    private final SyncJobDAO jobs = new SyncJobDAO();

    @TempDir
    Path directory;

    @BeforeAll
    static void initSchema() throws Exception {
        DbConnectionManager.initSchema();
    }

    @Test
    void ownerCanRemoveBackupWithoutTouchingOriginal() throws Exception {
        int owner = newOwner();
        try {
            Path staging = Files.createDirectory(directory.resolve("staging"));
            Path original = Files.writeString(directory.resolve("report.txt"), "original");
            Path copy = Files.copy(original, staging.resolve("stored-report.txt"));
            BackupFile file = files.insert(owner, "report.txt", copy.getFileName().toString(),
                    8, "0123456789abcdef0123456789abcdef", copy.toString());
            jobs.createJob(file.fileId(), "B2");
            jobs.markSuccess(file.fileId(), "B2", "backup-key");
            new RestoreLogDAO().recordAttempt(file.fileId(), "B2", RestoreOutcome.SUCCESS, "restored", false);
            CloudProvider provider = mock(CloudProvider.class);
            BackupRemovalService service = new BackupRemovalService(files, jobs, Map.of("B2", provider), staging);

            assertEquals(Result.NOT_FOUND, service.remove(-1, file.fileId()));
            verifyNoInteractions(provider);
            assertEquals(Result.REMOVED, service.remove(owner, file.fileId()));
            verify(provider).deleteBackup("stored-report.txt", "backup-key");
            assertFalse(Files.exists(copy));
            assertEquals("original", Files.readString(original));
            assertTrue(files.findById(file.fileId()).isEmpty());
            assertTrue(jobs.findByFileId(file.fileId()).isEmpty());
            assertTrue(new RestoreLogDAO().findByFileId(file.fileId()).isEmpty());
        } finally {
            deleteOwner(owner);
        }
    }

    @Test
    void incompleteRemovalBlocksSyncAndCanBeRetried() throws Exception {
        int owner = newOwner();
        try {
            BackupFile file = files.insert(owner, "report.txt", "stored-report.txt",
                    8, "0123456789abcdef0123456789abcdef", null);
            int pendingJob = jobs.createJob(file.fileId(), "B2").jobId();
            int failedJob = jobs.createJob(file.fileId(), "GOOGLE_DRIVE").jobId();
            jobs.markFailed(file.fileId(), "GOOGLE_DRIVE");
            CloudProvider b2 = mock(CloudProvider.class);
            CloudProvider drive = mock(CloudProvider.class);
            doThrow(new ProviderSyncException("Google Drive", "delete")).doNothing()
                    .when(drive).deleteBackup("stored-report.txt", null);
            var providers = Map.of("B2", b2, "GOOGLE_DRIVE", drive);
            var service = new BackupRemovalService(files, jobs, providers, directory);

            assertEquals(Result.BUSY, files.tryWithFileLock(file.fileId(),
                    conn -> service.remove(owner, file.fileId())).orElseThrow());
            verifyNoInteractions(b2, drive);
            assertEquals(Result.INCOMPLETE, service.remove(owner, file.fileId()));
            assertTrue(files.isRemovalPending(file.fileId()));
            assertFalse(jobs.findPendingJobIds(1000).contains(pendingJob));
            assertFalse(jobs.resetJobForManualRetry(failedJob));
            assertEquals(Result.REMOVED,
                    new BackupRemovalService(files, jobs, providers, directory).remove(owner, file.fileId()));
            assertFalse(files.isRemovalPending(file.fileId()));
            verify(b2, times(2)).deleteBackup("stored-report.txt", null);
        } finally {
            deleteOwner(owner);
        }
    }

    private int newOwner() throws Exception {
        return new UserDAO().register("Removal test", UUID.randomUUID() + "@example.test", "test-password").userId();
    }

    private void deleteOwner(int owner) throws Exception {
        try (var conn = DbConnectionManager.getConnection();
             var stmt = conn.prepareStatement("DELETE FROM users WHERE user_id = ?")) {
            stmt.setInt(1, owner);
            stmt.executeUpdate();
        }
    }
}
