package edu.cool.backup.service;

import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.util.ConfigLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.SQLException;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Background watchdog for detecting and self-healing stuck synchronization jobs.
 * Section 5.4 (Flow C: Self-healing).
 * <p>
 * If Tomcat or the application crashes mid-sync, active jobs remain in the 'SYNCING' state.
 * The Watchdog periodically queries for jobs stuck in 'SYNCING' past the configured timeout
 * and resets them to 'PENDING', allowing the JobPoller to pick them up and finish.
 * <p>
 * MERN equivalent: BullMQ stalled job watchdog / node-cron cleanup task.
 */
public class Watchdog implements Runnable, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(Watchdog.class);

    private final SyncJobDAO syncJobDAO;
    private final int timeoutSeconds;
    private final ScheduledExecutorService scheduler;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private ScheduledFuture<?> scheduledTask;

    /**
     * Default constructor using ConfigLoader settings.
     */
    public Watchdog() {
        this(new SyncJobDAO(), ConfigLoader.getInt("WATCHDOG_TIMEOUT_SECONDS", 120));
    }

    /**
     * Parameterized constructor for custom timeout or testing.
     */
    public Watchdog(SyncJobDAO syncJobDAO, int timeoutSeconds) {
        this.syncJobDAO = syncJobDAO;
        this.timeoutSeconds = timeoutSeconds;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "Watchdog-Service-Thread");
            t.setDaemon(true);
            return t;
        });
        log.info("Initialized Watchdog with stuck-job timeout threshold of {} seconds", timeoutSeconds);
    }

    /**
     * Starts the scheduled watchdog check at a fixed interval.
     */
    public synchronized void start(long intervalSeconds) {
        if (running.get()) {
            return;
        }
        running.set(true);
        scheduledTask = scheduler.scheduleWithFixedDelay(this, 10, intervalSeconds, TimeUnit.SECONDS);
        log.info("Watchdog started, running check every {} seconds", intervalSeconds);
    }

    /**
     * Scheduled task callback.
     */
    @Override
    public void run() {
        try {
            runOnce();
        } catch (Exception e) {
            log.error("Unhandled error during Watchdog cycle: {}", e.getMessage(), e);
        }
    }

    /**
     * Executes a single watchdog self-healing cycle.
     * Can be invoked directly during tests or on-demand.
     *
     * @return Number of stuck jobs reset back to PENDING.
     */
    public int runOnce() throws SQLException {
        log.debug("Watchdog executing self-healing scan for jobs stuck in SYNCING > {}s...", timeoutSeconds);
        int resetCount = syncJobDAO.resetStuckJobs(timeoutSeconds);
        if (resetCount > 0) {
            log.warn("Watchdog self-healed {} stuck jobs back to PENDING state.", resetCount);
        }
        return resetCount;
    }

    public boolean isRunning() {
        return running.get();
    }

    public int getTimeoutSeconds() {
        return timeoutSeconds;
    }

    @Override
    public synchronized void close() {
        if (!running.get()) {
            return;
        }
        running.set(false);
        if (scheduledTask != null) {
            scheduledTask.cancel(true);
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
        log.info("Watchdog stopped.");
    }
}

