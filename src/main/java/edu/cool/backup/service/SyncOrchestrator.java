package edu.cool.backup.service;

import edu.cool.backup.dao.BackupFileDAO;
import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.exception.BackupException;
import edu.cool.backup.exception.ChecksumMismatchException;
import edu.cool.backup.model.BackupFile;
import edu.cool.backup.provider.B2Provider;
import edu.cool.backup.provider.CloudProvider;
import edu.cool.backup.provider.DriveProvider;
import edu.cool.backup.util.ConfigLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.*;

/**
 * Orchestrates dual-cloud parallel uploads, integrity checks, and exponential backoff retries.
 * Section 9.3 reference implementation.
 * MERN equivalent: Dual-cloud Promise.all worker orchestrator.
 */
public class SyncOrchestrator implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(SyncOrchestrator.class);

    private final ExecutorService pool;
    private final Map<String, CloudProvider> providers;
    private final SyncJobDAO jobs;
    private final BackupFileDAO files;
    private final int maxAttempts;
    private final long baseBackoffMs;

    /**
     * Default constructor using production providers and configuration.
     */
    public SyncOrchestrator() {
        this(
                createDefaultProviders(),
                new SyncJobDAO(),
                new BackupFileDAO(),
                ConfigLoader.getInt("SYNC_MAX_ATTEMPTS", 3),
                ConfigLoader.getLong("SYNC_BACKOFF_MS", 5000),
                Executors.newFixedThreadPool(4) // Pool size 4, never 1!
        );
    }

    /**
     * Parameterized constructor for dependency injection and testing.
     */
    public SyncOrchestrator(Map<String, CloudProvider> providers,
                            SyncJobDAO jobs,
                            BackupFileDAO files,
                            int maxAttempts,
                            long baseBackoffMs,
                            ExecutorService pool) {
        this.providers = new HashMap<>(providers);
        this.jobs = jobs;
        this.files = files;
        this.maxAttempts = maxAttempts;
        this.baseBackoffMs = baseBackoffMs;
        this.pool = pool;

        log.info("Initialized SyncOrchestrator with {} providers: {}, maxAttempts={}, baseBackoffMs={}",
                this.providers.size(), this.providers.keySet(), this.maxAttempts, this.baseBackoffMs);
    }

    private static Map<String, CloudProvider> createDefaultProviders() {
        Map<String, CloudProvider> map = new HashMap<>();
        try {
            map.put("B2", new B2Provider());
        } catch (Exception e) {
            log.warn("Could not initialize B2Provider on startup: {}", e.getMessage());
        }
        try {
            map.put("GOOGLE_DRIVE", new DriveProvider());
        } catch (Exception e) {
            log.warn("Could not initialize DriveProvider on startup: {}", e.getMessage());
        }
        return map;
    }

    /**
     * Processes dual-provider parallel synchronization for a backup file.
     * Both uploads run concurrently on separate threads.
     * Staging copy is deleted ONLY when both providers reach SUCCESS.
     */
    public void process(BackupFile f) {
        try {
            files.tryWithFileLock(f.fileId(), conn -> {
                if (files.findById(conn, f.fileId()).isPresent() && !files.isRemovalPending(conn, f.fileId())) {
                    processLocked(f);
                }
                return true;
            });
        } catch (SQLException e) {
            log.error("Could not lock backup {} for synchronization", f.fileId(), e);
        }
    }

    private void processLocked(BackupFile f) {
        log.info("Starting dual-cloud sync for backup file #{} ('{}')", f.fileId(), f.originalName());

        List<Future<Boolean>> results = new ArrayList<>();

        // Submit one task per provider to the thread pool concurrently
        for (CloudProvider p : providers.values()) {
            results.add(pool.submit(() -> syncOne(p, f)));
        }

        // Keep the backup locked until each provider has stopped writing to it.
        boolean interrupted = false;
        for (Future<Boolean> r : results) {
            while (true) {
                try {
                    r.get();
                    break;
                } catch (InterruptedException e) {
                    interrupted = true;
                } catch (ExecutionException | CancellationException e) {
                    log.error("Sync task failed for file #{}", f.fileId(), e);
                    break;
                }
            }
        }
        if (interrupted) Thread.currentThread().interrupt();

        // Check overall status in MySQL
        try {
            if (jobs.allSucceeded(f.fileId())) {
                log.info("Both providers reported SUCCESS for file #{}. Deleting local staging copy.", f.fileId());
                f.deleteStagingCopy();
                files.clearStagingPath(f.fileId());
            } else {
                log.warn("Not all providers succeeded for file #{}. Staging copy preserved for retry.", f.fileId());
            }
        } catch (Exception e) {
            log.error("Error evaluating allSucceeded for file #{}: {}", f.fileId(), e.getMessage(), e);
        }
    }

    /**
     * Executes upload and verification for a single provider with exponential backoff retries.
     */
    public boolean syncOne(CloudProvider p, BackupFile f) {
        String threadName = Thread.currentThread().getName();
        log.info("[{}] Starting sync for provider '{}' on file #{} ('{}')",
                threadName, p.name(), f.fileId(), f.originalName());

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                jobs.markSyncing(f.fileId(), p.name());

                File stagingFile = new File(f.stagingPath());
                if (!stagingFile.exists()) {
                    throw new BackupException("Local staging file is missing: " + f.stagingPath());
                }

                // 1. Upload
                String remoteId = p.upload(stagingFile, f.storedName());

                // 2. Integrity Verification
                verify(p, remoteId, f);

                // 3. Mark SUCCESS in MySQL
                jobs.markSuccess(f.fileId(), p.name(), remoteId);
                log.info("[{}] Provider '{}' sync SUCCEEDED on attempt {} for file #{}",
                        threadName, p.name(), attempt, f.fileId());
                return true;

            } catch (BackupException | SQLException e) {
                log.warn("[{}] Provider '{}' attempt {}/{} failed for file #{}: {}",
                        threadName, p.name(), attempt, maxAttempts, f.fileId(), e.getMessage());

                try {
                    jobs.recordError(f.fileId(), p.name(), e.getMessage());
                } catch (Exception dbEx) {
                    log.error("Failed to record error in DB: {}", dbEx.getMessage());
                }

                if (attempt == maxAttempts) {
                    try {
                        jobs.markFailed(f.fileId(), p.name());
                    } catch (Exception dbEx) {
                        log.error("Failed to mark FAILED in DB: {}", dbEx.getMessage());
                    }
                    return false;
                }

                // Exponential backoff sleep: 1x, 2x, 4x base delay
                long sleepMs = baseBackoffMs * (1L << (attempt - 1));
                log.info("[{}] Waiting {} ms before retry attempt {} for provider '{}'",
                        threadName, sleepMs, attempt + 1, p.name());
                try {
                    Thread.sleep(sleepMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
        }
        return false;
    }

    /**
     * Performs post-upload integrity verification against provider metadata.
     */
    private void verify(CloudProvider p, String remoteId, BackupFile f) throws BackupException {
        // 1. Size Check (mandatory across all providers)
        long remoteSize = p.remoteSize(remoteId);
        if (remoteSize != f.sizeBytes()) {
            throw new ChecksumMismatchException(
                    f.originalName(),
                    "size " + f.sizeBytes(),
                    "size " + remoteSize
            );
        }

        // 2. MD5 Check (if supported by provider)
        String remoteMd5 = p.remoteMd5(remoteId);
        if (remoteMd5 != null && !remoteMd5.isBlank()) {
            if (!remoteMd5.equalsIgnoreCase(f.md5Hex())) {
                throw new ChecksumMismatchException(
                        f.originalName(),
                        "md5 " + f.md5Hex(),
                        "md5 " + remoteMd5
                );
            }
        }
    }

    public Map<String, CloudProvider> getProviders() {
        return Collections.unmodifiableMap(providers);
    }

    @Override
    public void close() {
        pool.shutdown();
        try {
            if (!pool.awaitTermination(5, TimeUnit.SECONDS)) {
                pool.shutdownNow();
            }
        } catch (InterruptedException e) {
            pool.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
