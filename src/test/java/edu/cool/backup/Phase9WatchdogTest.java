package edu.cool.backup;

import edu.cool.backup.dao.BackupFileDAO;
import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.dao.UserDAO;
import edu.cool.backup.model.BackupFile;
import edu.cool.backup.model.SyncJob;
import edu.cool.backup.model.User;
import edu.cool.backup.service.Watchdog;
import edu.cool.backup.util.DbConnectionManager;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 9 Verification Test: Watchdog & Self-Healing Service.
 * Tests Section 5.4 Flow C (Self-healing stuck sync jobs):
 * 1. Simulates an aborted sync job stuck in 'SYNCING' with started_at in the past (> timeout).
 * 2. Runs Watchdog.runOnce() and verifies status transitions back to 'PENDING'.
 * 3. Verifies that fresh 'SYNCING' jobs (under timeout) are NOT prematurely reset.
 * 4. Verifies that terminal jobs ('SUCCESS', 'FAILED') are untouched.
 */
public class Phase9WatchdogTest {

    private static UserDAO userDAO;
    private static BackupFileDAO fileDAO;
    private static SyncJobDAO syncJobDAO;
    private static User testUser;

    @BeforeAll
    static void setUp() throws Exception {
        DbConnectionManager.initSchema();
        userDAO = new UserDAO();
        fileDAO = new BackupFileDAO();
        syncJobDAO = new SyncJobDAO();

        String email = "watchdog_" + UUID.randomUUID().toString().substring(0, 8) + "@test.com";
        testUser = userDAO.register("Watchdog Tester", email, "SecurePassword123!");
    }

    @AfterAll
    static void tearDown() throws Exception {
        // Clean up test rows
        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM users WHERE user_id = ?")) {
            ps.setInt(1, testUser.userId());
            ps.executeUpdate();
        }
    }

    @Test
    @DisplayName("Watchdog resets stuck SYNCING job older than timeout back to PENDING")
    void testWatchdogResetsStuckJob() throws Exception {
        // 1. Create a dummy file and sync job
        String safeName = "stuck_test_" + System.currentTimeMillis() + ".txt";
        BackupFile file = fileDAO.insert(testUser.userId(), safeName, "stored_" + safeName, 1024L, "d41d8cd98f00b204e9800998ecf8427e", "./staging/" + safeName);
        SyncJob job = syncJobDAO.createJob(file.fileId(), "B2");

        // 2. Simulate job getting stuck in SYNCING 300 seconds ago (5 mins ago)
        simulateStuckJob(job.jobId(), 300);

        // Verify it is currently SYNCING
        Optional<SyncJob> beforeScan = syncJobDAO.findById(job.jobId());
        assertTrue(beforeScan.isPresent());
        assertEquals(SyncJob.SyncStatus.SYNCING, beforeScan.get().status());

        // 3. Run Watchdog with a 120s timeout threshold
        try (Watchdog watchdog = new Watchdog(syncJobDAO, 120)) {
            int resetCount = watchdog.runOnce();
            assertTrue(resetCount >= 1, "Watchdog should have found and reset at least 1 stuck job");
        }

        // 4. Verify job transitioned back to PENDING
        Optional<SyncJob> afterScan = syncJobDAO.findById(job.jobId());
        assertTrue(afterScan.isPresent());
        assertEquals(SyncJob.SyncStatus.PENDING, afterScan.get().status(), "Stuck job should be reset to PENDING");
        assertNull(afterScan.get().startedAt(), "started_at timestamp should be cleared");
    }

    @Test
    @DisplayName("Watchdog ignores actively SYNCING job within timeout threshold")
    void testWatchdogIgnoresFreshSyncingJob() throws Exception {
        // 1. Create file and job
        String safeName = "fresh_test_" + System.currentTimeMillis() + ".txt";
        BackupFile file = fileDAO.insert(testUser.userId(), safeName, "stored_" + safeName, 2048L, "d41d8cd98f00b204e9800998ecf8427e", "./staging/" + safeName);
        SyncJob job = syncJobDAO.createJob(file.fileId(), "GOOGLE_DRIVE");

        // 2. Mark syncing only 10 seconds ago (fresh job actively running)
        simulateStuckJob(job.jobId(), 10);

        // 3. Run Watchdog with 120s threshold
        try (Watchdog watchdog = new Watchdog(syncJobDAO, 120)) {
            watchdog.runOnce();
        }

        // 4. Verify job remains in SYNCING state
        Optional<SyncJob> afterScan = syncJobDAO.findById(job.jobId());
        assertTrue(afterScan.isPresent());
        assertEquals(SyncJob.SyncStatus.SYNCING, afterScan.get().status(), "Fresh SYNCING job must not be touched by watchdog");
    }

    @Test
    @DisplayName("Watchdog does not touch terminal SUCCESS or FAILED jobs")
    void testWatchdogIgnoresCompletedOrFailedJobs() throws Exception {
        String safeName = "terminal_test_" + System.currentTimeMillis() + ".txt";
        BackupFile file = fileDAO.insert(testUser.userId(), safeName, "stored_" + safeName, 512L, "d41d8cd98f00b204e9800998ecf8427e", "./staging/" + safeName);
        SyncJob successJob = syncJobDAO.createJob(file.fileId(), "B2");
        SyncJob failedJob = syncJobDAO.createJob(file.fileId(), "GOOGLE_DRIVE");

        syncJobDAO.markSuccess(file.fileId(), "B2", "remote-b2-id");
        syncJobDAO.markFailed(file.fileId(), "GOOGLE_DRIVE");

        // Run Watchdog
        try (Watchdog watchdog = new Watchdog(syncJobDAO, 60)) {
            watchdog.runOnce();
        }

        // Verify status remains intact
        assertEquals(SyncJob.SyncStatus.SUCCESS, syncJobDAO.findById(successJob.jobId()).get().status());
        assertEquals(SyncJob.SyncStatus.FAILED, syncJobDAO.findById(failedJob.jobId()).get().status());
    }

    private void simulateStuckJob(int jobId, int secondsAgo) throws SQLException {
        String sql = "UPDATE sync_jobs SET status='SYNCING', started_at = NOW() - INTERVAL ? SECOND WHERE job_id = ?";
        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, secondsAgo);
            ps.setInt(2, jobId);
            ps.executeUpdate();
        }
    }
}

