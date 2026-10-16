package edu.cool.backup.service;

import edu.cool.backup.dao.BackupFileDAO;
import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.model.BackupFile;
import edu.cool.backup.model.SyncJob;
import edu.cool.backup.provider.CloudProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Background worker service claiming and dispatching PENDING sync jobs.
 * Uses atomic conditional SQL update (Section 9.4) to eliminate duplicate processing.
 * MERN equivalent: BullMQ / background queue consumer.
 */
public class JobPoller implements Runnable, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(JobPoller.class);

    private final SyncJobDAO syncJobDAO;
    private final BackupFileDAO backupFileDAO;
    private final SyncOrchestrator orchestrator;
    private final ScheduledExecutorService scheduler;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private ScheduledFuture<?> pollingTask;

    public JobPoller(SyncOrchestrator orchestrator) {
        this(orchestrator, new SyncJobDAO(), new BackupFileDAO());
    }

    public JobPoller(SyncOrchestrator orchestrator, SyncJobDAO syncJobDAO, BackupFileDAO backupFileDAO) {
        this.orchestrator = orchestrator;
        this.syncJobDAO = syncJobDAO;
        this.backupFileDAO = backupFileDAO;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "JobPoller-Thread");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Starts background polling at regular intervals.
     */
    public synchronized void start(long intervalMs) {
        if (running.get()) {
            return;
        }
        running.set(true);
        pollingTask = scheduler.scheduleWithFixedDelay(this, 500, intervalMs, TimeUnit.MILLISECONDS);
        log.info("JobPoller started with polling interval {} ms", intervalMs);
    }

    /**
     * Executes one polling cycle.
     */
    @Override
    public void run() {
        try {
            pollOnce();
        } catch (Exception e) {
            log.error("Unhandled error in JobPoller cycle: {}", e.getMessage(), e);
        }
    }

    /**
     * Queries and claims pending jobs atomically.
     * Can be invoked directly during unit tests to execute synchronously.
     */
    public int pollOnce() throws SQLException {
        List<Integer> candidateIds = syncJobDAO.findPendingJobIds(10);
        int claimedCount = 0;

        for (int jobId : candidateIds) {
            // Section 9.4: Atomic claim via conditional UPDATE
            boolean claimed = syncJobDAO.claimJob(jobId);
            if (!claimed) {
                // Another thread or server process won the race
                continue;
            }

            claimedCount++;
            log.info("JobPoller claimed job #{}", jobId);

            Optional<SyncJob> jobOpt = syncJobDAO.findById(jobId);
            if (jobOpt.isEmpty()) {
                continue;
            }

            SyncJob job = jobOpt.get();
            Optional<BackupFile> fileOpt = backupFileDAO.findById(job.fileId());
            if (fileOpt.isEmpty()) {
                log.error("BackupFile #{} not found for claimed job #{}", job.fileId(), jobId);
                syncJobDAO.markFailed(job.fileId(), job.provider());
                continue;
            }

            BackupFile file = fileOpt.get();
            CloudProvider provider = orchestrator.getProviders().get(job.provider());

            if (provider == null) {
                log.error("Cloud provider '{}' not registered in orchestrator for job #{}", job.provider(), jobId);
                syncJobDAO.markFailed(job.fileId(), job.provider());
                continue;
            }

            // Execute sync
            orchestrator.syncOne(provider, file);

            // If all succeeded, delete staging copy
            if (syncJobDAO.allSucceeded(file.fileId())) {
                log.info("Both jobs complete for file #{}. Cleaning staging copy.", file.fileId());
                file.deleteStagingCopy();
                backupFileDAO.clearStagingPath(file.fileId());
            }
        }

        return claimedCount;
    }

    @Override
    public synchronized void close() {
        if (!running.get()) {
            return;
        }
        running.set(false);
        if (pollingTask != null) {
            pollingTask.cancel(true);
        }
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(2, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
        log.info("JobPoller stopped.");
    }
}

