package edu.cool.backup;

import edu.cool.backup.dao.BackupFileDAO;
import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.dao.UserDAO;
import edu.cool.backup.exception.ProviderSyncException;
import edu.cool.backup.model.BackupFile;
import edu.cool.backup.model.SyncJob;
import edu.cool.backup.model.SyncJob.SyncStatus;
import edu.cool.backup.model.User;
import edu.cool.backup.provider.CloudProvider;
import edu.cool.backup.service.JobPoller;
import edu.cool.backup.service.SyncOrchestrator;
import edu.cool.backup.util.ChecksumUtil;
import edu.cool.backup.util.DbConnectionManager;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Phase 8: SyncOrchestrator Parallel Upload, Verify, and Retry Tests")
class Phase8SyncOrchestratorTest {

    private static final Logger log = LoggerFactory.getLogger(Phase8SyncOrchestratorTest.class);

    private static User testUser;
    private static BackupFileDAO backupFileDAO;
    private static SyncJobDAO syncJobDAO;

    @BeforeAll
    static void setUp() throws Exception {
        DbConnectionManager.initSchema();
        UserDAO userDAO = new UserDAO();
        testUser = userDAO.register("Orchestrator User", "orch_" + UUID.randomUUID().toString().substring(0, 8) + "@test.com", "Password123!");
        backupFileDAO = new BackupFileDAO();
        syncJobDAO = new SyncJobDAO();
    }

    @AfterAll
    static void tearDown() {
        DbConnectionManager.shutdown();
    }

    private BackupFile createStagedBackupFile(String prefix) throws IOException, SQLException {
        File stagingDir = new File("./staging");
        stagingDir.mkdirs();

        File tempFile = File.createTempFile(prefix + "_", ".txt", stagingDir);
        try (FileWriter w = new FileWriter(tempFile)) {
            w.write("Payload for " + prefix + " at " + System.currentTimeMillis() + "\n");
            w.write("UUID: " + UUID.randomUUID() + "\n");
        }

        String safeName = tempFile.getName();
        long size = tempFile.length();
        String md5 = ChecksumUtil.md5Hex(tempFile);
        String storedName = "stored_" + safeName;

        BackupFile f = backupFileDAO.insert(testUser.userId(), safeName, storedName, size, md5, tempFile.getAbsolutePath());
        syncJobDAO.createJob(f.fileId(), "PROVIDER_A");
        syncJobDAO.createJob(f.fileId(), "PROVIDER_B");
        return f;
    }

    @Test
    @DisplayName("Proof 1: Both providers succeed -> both reach SUCCESS and staging copy is deleted")
    void testProof1BothProvidersSucceed() throws Exception {
        MockProvider providerA = new MockProvider("PROVIDER_A", false, 0);
        MockProvider providerB = new MockProvider("PROVIDER_B", false, 0);

        Map<String, CloudProvider> map = Map.of("PROVIDER_A", providerA, "PROVIDER_B", providerB);
        ExecutorService pool = Executors.newFixedThreadPool(4);

        try (SyncOrchestrator orchestrator = new SyncOrchestrator(map, syncJobDAO, backupFileDAO, 3, 50, pool)) {
            BackupFile file = createStagedBackupFile("proof1");

            // Process parallel sync
            orchestrator.process(file);

            // Assertions
            List<SyncJob> jobs = syncJobDAO.findByFileId(file.fileId());
            assertEquals(2, jobs.size());
            for (SyncJob j : jobs) {
                assertEquals(SyncStatus.SUCCESS, j.status(), "Both jobs must reach SUCCESS");
                assertNotNull(j.remoteId(), "Remote ID should be recorded");
            }

            // Staging copy must be deleted once both succeed
            assertFalse(new File(file.stagingPath()).exists(), "Staging file on disk must be deleted");
            Optional<BackupFile> refreshed = backupFileDAO.findById(file.fileId());
            assertTrue(refreshed.isPresent());
            assertNull(refreshed.get().stagingPath(), "staging_path in MySQL must be cleared to NULL");
        }
    }

    @Test
    @DisplayName("Proof 2: One broken provider does not stop the other -> A FAILED, B SUCCESS, staging copy kept")
    void testProof2OneBrokenProviderDoesNotStopTheOther() throws Exception {
        // Provider A always throws; Provider B succeeds
        MockProvider brokenA = new MockProvider("PROVIDER_A", true, 0);
        MockProvider workingB = new MockProvider("PROVIDER_B", false, 0);

        Map<String, CloudProvider> map = Map.of("PROVIDER_A", brokenA, "PROVIDER_B", workingB);
        ExecutorService pool = Executors.newFixedThreadPool(4);

        // Fast backoff (20 ms) for unit test
        try (SyncOrchestrator orchestrator = new SyncOrchestrator(map, syncJobDAO, backupFileDAO, 3, 20, pool)) {
            BackupFile file = createStagedBackupFile("proof2");

            orchestrator.process(file);

            List<SyncJob> jobs = syncJobDAO.findByFileId(file.fileId());
            assertEquals(2, jobs.size());

            SyncJob jobA = jobs.stream().filter(j -> j.provider().equals("PROVIDER_A")).findFirst().orElseThrow();
            SyncJob jobB = jobs.stream().filter(j -> j.provider().equals("PROVIDER_B")).findFirst().orElseThrow();

            // Broken provider ends as FAILED after 3 attempts
            assertEquals(SyncStatus.FAILED, jobA.status(), "Broken provider must end as FAILED");
            assertEquals(3, jobA.attempts(), "Must have made 3 attempts before marking FAILED");
            assertNotNull(jobA.lastError(), "Error message must be recorded in MySQL");

            // Working provider succeeded unaffected!
            assertEquals(SyncStatus.SUCCESS, jobB.status(), "Working provider must succeed unaffected");

            // CRITICAL: Staging copy must be PRESERVED so failed provider can be retried later
            assertTrue(new File(file.stagingPath()).exists(), "Staging copy must NOT be deleted if any provider failed");

            // Clean up test file
            new File(file.stagingPath()).delete();
        }
    }

    @Test
    @DisplayName("Proof 3: Three files uploaded together run concurrently on worker threads")
    void testProof3ConcurrentExecution() throws Exception {
        AtomicInteger maxConcurrency = new AtomicInteger(0);
        AtomicInteger activeThreads = new AtomicInteger(0);

        CloudProvider concurrentA = new ConcurrencyTrackingProvider("PROVIDER_A", activeThreads, maxConcurrency, 100);
        CloudProvider concurrentB = new ConcurrencyTrackingProvider("PROVIDER_B", activeThreads, maxConcurrency, 100);

        Map<String, CloudProvider> map = Map.of("PROVIDER_A", concurrentA, "PROVIDER_B", concurrentB);
        ExecutorService pool = Executors.newFixedThreadPool(6); // 6 worker threads

        try (SyncOrchestrator orchestrator = new SyncOrchestrator(map, syncJobDAO, backupFileDAO, 3, 10, pool)) {
            BackupFile file1 = createStagedBackupFile("concurrent1");
            BackupFile file2 = createStagedBackupFile("concurrent2");
            BackupFile file3 = createStagedBackupFile("concurrent3");

            ExecutorService callerService = Executors.newFixedThreadPool(3);
            Future<?> f1 = callerService.submit(() -> orchestrator.process(file1));
            Future<?> f2 = callerService.submit(() -> orchestrator.process(file2));
            Future<?> f3 = callerService.submit(() -> orchestrator.process(file3));

            f1.get(10, TimeUnit.SECONDS);
            f2.get(10, TimeUnit.SECONDS);
            f3.get(10, TimeUnit.SECONDS);
            callerService.shutdown();

            log.info("Max recorded concurrent upload threads: {}", maxConcurrency.get());
            assertTrue(maxConcurrency.get() >= 2,
                    "Concurrently processing 3 files must result in >= 2 simultaneous worker threads");
        }
    }

    @Test
    @DisplayName("Verify atomic claiming in SyncJobDAO: only 1 thread wins the race")
    void testAtomicClaimingRaceCondition() throws Exception {
        BackupFile file = createStagedBackupFile("atomic_claim");
        List<SyncJob> jobs = syncJobDAO.findByFileId(file.fileId());
        int jobId = jobs.get(0).jobId();

        int threadCount = 4;
        ExecutorService racePool = Executors.newFixedThreadPool(threadCount);
        CyclicBarrier barrier = new CyclicBarrier(threadCount);
        AtomicInteger successClaims = new AtomicInteger(0);

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            futures.add(racePool.submit(() -> {
                try {
                    barrier.await(); // Start all threads at the exact same millisecond
                    if (syncJobDAO.claimJob(jobId)) {
                        successClaims.incrementAndGet();
                    }
                } catch (Exception ignored) {
                }
            }));
        }

        for (Future<?> f : futures) {
            f.get();
        }
        racePool.shutdown();

        assertEquals(1, successClaims.get(),
                "Exactly 1 thread must successfully claim the PENDING job; all other threads must receive false");

        // Clean up
        new File(file.stagingPath()).delete();
    }

    @Test
    @DisplayName("Verify JobPoller claims PENDING jobs and dispatches to orchestrator")
    void testJobPollerCycle() throws Exception {
        MockProvider providerA = new MockProvider("PROVIDER_A", false, 0);
        MockProvider providerB = new MockProvider("PROVIDER_B", false, 0);
        Map<String, CloudProvider> map = Map.of("PROVIDER_A", providerA, "PROVIDER_B", providerB);

        try (SyncOrchestrator orchestrator = new SyncOrchestrator(map, syncJobDAO, backupFileDAO, 3, 10, Executors.newFixedThreadPool(4));
             JobPoller poller = new JobPoller(orchestrator, syncJobDAO, backupFileDAO)) {

            BackupFile file = createStagedBackupFile("job_poller");

            // Execute one polling cycle
            int claimed = poller.pollOnce();
            assertTrue(claimed >= 2, "JobPoller should have claimed at least the 2 pending jobs");

            // Check that jobs were completed
            List<SyncJob> jobs = syncJobDAO.findByFileId(file.fileId());
            assertTrue(jobs.stream().allMatch(j -> j.status() == SyncStatus.SUCCESS));
        }
    }

    // --- Mock Cloud Provider Implementations ---

    private static class MockProvider implements CloudProvider {
        private final String name;
        private final boolean fails;
        private final long artificialDelayMs;
        private final ConcurrentHashMap<String, Long> sizes = new ConcurrentHashMap<>();

        MockProvider(String name, boolean fails, long artificialDelayMs) {
            this.name = name;
            this.fails = fails;
            this.artificialDelayMs = artificialDelayMs;
        }

        @Override public String name() { return name; }

        @Override
        public String upload(File local, String remoteName) throws ProviderSyncException {
            if (artificialDelayMs > 0) {
                try { Thread.sleep(artificialDelayMs); } catch (InterruptedException ignored) {}
            }
            if (fails) {
                throw new ProviderSyncException(name, "simulated network failure during upload");
            }
            String remoteId = "mock-remote-" + remoteName;
            sizes.put(remoteId, local.length());
            return remoteId;
        }

        @Override public void download(String remoteId, File destination) {}
        @Override public void delete(String remoteId) { sizes.remove(remoteId); }
        @Override public long remoteSize(String remoteId) { return sizes.getOrDefault(remoteId, 0L); }
        @Override public String remoteMd5(String remoteId) { return null; }
    }

    private static class ConcurrencyTrackingProvider implements CloudProvider {
        private final String name;
        private final AtomicInteger activeThreads;
        private final AtomicInteger maxConcurrency;
        private final long sleepMs;
        private final ConcurrentHashMap<String, Long> sizes = new ConcurrentHashMap<>();

        ConcurrencyTrackingProvider(String name, AtomicInteger activeThreads, AtomicInteger maxConcurrency, long sleepMs) {
            this.name = name;
            this.activeThreads = activeThreads;
            this.maxConcurrency = maxConcurrency;
            this.sleepMs = sleepMs;
        }

        @Override public String name() { return name; }

        @Override
        public String upload(File local, String remoteName) {
            int current = activeThreads.incrementAndGet();
            maxConcurrency.updateAndGet(max -> Math.max(max, current));
            String remoteId = "remote-" + remoteName;
            sizes.put(remoteId, local.length());
            try {
                Thread.sleep(sleepMs);
            } catch (InterruptedException ignored) {
            } finally {
                activeThreads.decrementAndGet();
            }
            return remoteId;
        }

        @Override public void download(String remoteId, File destination) {}
        @Override public void delete(String remoteId) { sizes.remove(remoteId); }
        @Override public long remoteSize(String remoteId) { return sizes.getOrDefault(remoteId, 0L); }
        @Override public String remoteMd5(String remoteId) { return null; }
    }
}
