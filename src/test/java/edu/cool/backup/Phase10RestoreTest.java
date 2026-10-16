package edu.cool.backup;

import edu.cool.backup.dao.BackupFileDAO;
import edu.cool.backup.dao.RestoreLogDAO;
import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.dao.UserDAO;
import edu.cool.backup.exception.ProviderSyncException;
import edu.cool.backup.exception.RestoreFailedException;
import edu.cool.backup.model.BackupFile;
import edu.cool.backup.model.RestoreLog;
import edu.cool.backup.model.RestoreLog.RestoreOutcome;
import edu.cool.backup.model.User;
import edu.cool.backup.provider.CloudProvider;
import edu.cool.backup.service.RestoreService;
import edu.cool.backup.util.ChecksumUtil;
import edu.cool.backup.util.DbConnectionManager;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 10 Verification Test: Restore & Disaster Recovery.
 * Verifies:
 * 1. Happy path: Restore from Primary Provider succeeds, MD5 verified, audit logged (used_fallback=false).
 * 2. Disaster Recovery / Automatic Fallback: Primary fails -> successfully restores from Provider B, audit logged (used_fallback=true).
 * 3. Double failure: Both providers fail -> throws RestoreFailedException, audit logged with outcome=FAILED.
 */
@DisplayName("Phase 10: Disaster Recovery & Restore Fallback Tests")
public class Phase10RestoreTest {

    private static User testUser;
    private static BackupFileDAO fileDAO;
    private static SyncJobDAO syncJobDAO;
    private static RestoreLogDAO restoreLogDAO;

    @BeforeAll
    static void setUp() throws Exception {
        DbConnectionManager.initSchema();
        UserDAO userDAO = new UserDAO();
        fileDAO = new BackupFileDAO();
        syncJobDAO = new SyncJobDAO();
        restoreLogDAO = new RestoreLogDAO();

        String email = "restore_test_" + UUID.randomUUID().toString().substring(0, 8) + "@test.com";
        testUser = userDAO.register("Restore Tester", email, "Password123!");
    }

    @AfterAll
    static void tearDown() throws Exception {
        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM users WHERE user_id = ?")) {
            ps.setInt(1, testUser.userId());
            ps.executeUpdate();
        }
    }

    @Test
    @DisplayName("Test 1: Happy Path - Restores from Primary Provider with MD5 verification")
    void testRestorePrimarySuccess() throws Exception {
        String content = "Hello disaster recovery primary! " + UUID.randomUUID();
        File source = createTempPayload(content);
        String md5 = ChecksumUtil.md5Hex(source);

        BackupFile file = fileDAO.insert(testUser.userId(), source.getName(), "stored_" + source.getName(),
                source.length(), md5, null);

        syncJobDAO.createJob(file.fileId(), "B2");
        syncJobDAO.createJob(file.fileId(), "GOOGLE_DRIVE");
        syncJobDAO.markSuccess(file.fileId(), "B2", "remote-b2-key-1");
        syncJobDAO.markSuccess(file.fileId(), "GOOGLE_DRIVE", "remote-drive-id-1");

        // Provider A succeeds, Provider B is also available
        MockRestoreProvider provA = new MockRestoreProvider("B2", source, false);
        MockRestoreProvider provB = new MockRestoreProvider("GOOGLE_DRIVE", source, false);

        RestoreService restoreService = new RestoreService(fileDAO, syncJobDAO, restoreLogDAO,
                Map.of("B2", provA, "GOOGLE_DRIVE", provB), List.of("B2", "GOOGLE_DRIVE"));

        File dest = File.createTempFile("dest_restore_1_", ".txt");
        dest.deleteOnExit();

        File restored = restoreService.restoreFile(file.fileId(), dest);
        assertTrue(restored.exists());
        assertEquals(content, Files.readString(restored.toPath()));
        assertEquals(md5, ChecksumUtil.md5Hex(restored));

        // Verify audit log
        List<RestoreLog> logs = restoreLogDAO.findByFileId(file.fileId());
        assertFalse(logs.isEmpty());
        RestoreLog latest = logs.get(0);
        assertEquals(RestoreOutcome.SUCCESS, latest.outcome());
        assertEquals("B2", latest.provider());
        assertFalse(latest.usedFallback(), "Primary provider succeeded, so fallback should be false");
    }

    @Test
    @DisplayName("Test 2: Disaster Recovery Fallback - Primary fails, restores from secondary provider")
    void testRestoreFallbackWhenPrimaryFails() throws Exception {
        String content = "Hello secondary fallback payload! " + UUID.randomUUID();
        File source = createTempPayload(content);
        String md5 = ChecksumUtil.md5Hex(source);

        BackupFile file = fileDAO.insert(testUser.userId(), source.getName(), "stored_" + source.getName(),
                source.length(), md5, null);

        syncJobDAO.createJob(file.fileId(), "B2");
        syncJobDAO.createJob(file.fileId(), "GOOGLE_DRIVE");
        syncJobDAO.markSuccess(file.fileId(), "B2", "remote-b2-key-corrupted");
        syncJobDAO.markSuccess(file.fileId(), "GOOGLE_DRIVE", "remote-drive-id-valid");

        // Provider A fails (simulating outage or 404), Provider B succeeds
        MockRestoreProvider provA = new MockRestoreProvider("B2", source, true); // simulates failure
        MockRestoreProvider provB = new MockRestoreProvider("GOOGLE_DRIVE", source, false);

        RestoreService restoreService = new RestoreService(fileDAO, syncJobDAO, restoreLogDAO,
                Map.of("B2", provA, "GOOGLE_DRIVE", provB), List.of("B2", "GOOGLE_DRIVE"));

        File dest = File.createTempFile("dest_restore_2_", ".txt");
        dest.deleteOnExit();

        File restored = restoreService.restoreFile(file.fileId(), dest);
        assertTrue(restored.exists());
        assertEquals(content, Files.readString(restored.toPath()));

        // Verify audit log: should contain both FAILED entry for B2 and SUCCESS entry for GOOGLE_DRIVE (usedFallback=true)
        List<RestoreLog> logs = restoreLogDAO.findByFileId(file.fileId());
        assertEquals(2, logs.size());

        RestoreLog successEntry = logs.get(0); // newest first
        assertEquals(RestoreOutcome.SUCCESS, successEntry.outcome());
        assertEquals("GOOGLE_DRIVE", successEntry.provider());
        assertTrue(successEntry.usedFallback(), "Should indicate that fallback provider was utilized");

        RestoreLog failedEntry = logs.get(1);
        assertEquals(RestoreOutcome.FAILED, failedEntry.outcome());
        assertEquals("B2", failedEntry.provider());
    }

    @Test
    @DisplayName("Test 3: Both Providers Fail - Throws RestoreFailedException and records failure")
    void testRestoreBothProvidersFail() throws Exception {
        String content = "Content doomed to fail: " + UUID.randomUUID();
        File source = createTempPayload(content);
        String md5 = ChecksumUtil.md5Hex(source);

        BackupFile file = fileDAO.insert(testUser.userId(), source.getName(), "stored_" + source.getName(),
                source.length(), md5, null);

        syncJobDAO.createJob(file.fileId(), "B2");
        syncJobDAO.createJob(file.fileId(), "GOOGLE_DRIVE");
        syncJobDAO.markSuccess(file.fileId(), "B2", "remote-b2-key-fail");
        syncJobDAO.markSuccess(file.fileId(), "GOOGLE_DRIVE", "remote-drive-id-fail");

        MockRestoreProvider provA = new MockRestoreProvider("B2", source, true);
        MockRestoreProvider provB = new MockRestoreProvider("GOOGLE_DRIVE", source, true);

        RestoreService restoreService = new RestoreService(fileDAO, syncJobDAO, restoreLogDAO,
                Map.of("B2", provA, "GOOGLE_DRIVE", provB), List.of("B2", "GOOGLE_DRIVE"));

        File dest = File.createTempFile("dest_restore_3_", ".txt");
        dest.deleteOnExit();

        assertThrows(RestoreFailedException.class, () -> restoreService.restoreFile(file.fileId(), dest));

        List<RestoreLog> logs = restoreLogDAO.findByFileId(file.fileId());
        assertEquals(2, logs.size());
        assertEquals(RestoreOutcome.FAILED, logs.get(0).outcome());
        assertEquals(RestoreOutcome.FAILED, logs.get(1).outcome());
    }

    private File createTempPayload(String content) throws IOException {
        File f = File.createTempFile("restore_payload_", ".txt");
        f.deleteOnExit();
        try (FileWriter w = new FileWriter(f)) {
            w.write(content);
        }
        return f;
    }

    /**
     * Mock provider simulating downloads for disaster recovery testing.
     */
    static class MockRestoreProvider implements CloudProvider {
        private final String name;
        private final File payload;
        private final boolean simulateFailure;

        MockRestoreProvider(String name, File payload, boolean simulateFailure) {
            this.name = name;
            this.payload = payload;
            this.simulateFailure = simulateFailure;
        }

        @Override public String name() { return name; }

        @Override
        public String upload(File local, String remoteName) throws ProviderSyncException {
            return "mock-id-" + remoteName;
        }

        @Override
        public void download(String remoteId, File destination) throws ProviderSyncException {
            if (simulateFailure) {
                throw new ProviderSyncException(name, "Simulated cloud outage / 503 Service Unavailable");
            }
            try {
                Files.copy(payload.toPath(), destination.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                throw new ProviderSyncException(name, "Failed copying mock payload", e);
            }
        }

        @Override public void delete(String remoteId) {}
        @Override public long remoteSize(String remoteId) { return payload.length(); }
        @Override public String remoteMd5(String remoteId) {
            try { return ChecksumUtil.md5Hex(payload); } catch (Exception e) { return null; }
        }
    }
}
