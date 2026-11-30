package edu.cool.backup.service;

import edu.cool.backup.dao.BackupFileDAO;
import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.util.ConfigLoader;
import edu.cool.backup.util.DbConnectionManager;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;

/**
 * Starts the background sync workers with the web application.
 * Without this, jobs created by UploadServlet stay PENDING forever.
 */
@WebListener
public class BackgroundServicesListener implements ServletContextListener {

    private static final Logger log = LoggerFactory.getLogger(BackgroundServicesListener.class);

    private SyncOrchestrator orchestrator;
    private JobPoller poller;
    private Watchdog watchdog;

    @Override
    public void contextInitialized(ServletContextEvent sce) {
        initSchemaWithRetry();
        orchestrator = new SyncOrchestrator();
        sce.getServletContext().setAttribute(BackupRemovalService.class.getName(), new BackupRemovalService(
                new BackupFileDAO(), new SyncJobDAO(), orchestrator.getProviders(),
                Path.of(ConfigLoader.get("STAGING_DIR", "./staging"))));
        poller = new JobPoller(orchestrator);
        poller.start(2000);
        watchdog = new Watchdog();
        watchdog.start(30);
        log.info("Background sync services started (JobPoller, Watchdog).");
    }

    /**
     * Creates the database tables on startup. Without this a fresh MySQL database has no
     * tables and every login/register fails with a generic "system error".
     * Retries because MySQL can take a while to accept connections after its container starts.
     */
    private void initSchemaWithRetry() {
        final int maxAttempts = 30;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                DbConnectionManager.initSchema();
                return;
            } catch (Exception e) {
                log.warn("Schema initialization attempt {}/{} failed (database may still be starting): {}",
                        attempt, maxAttempts, e.getMessage());
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
        log.error("Could not initialize database schema after {} attempts; login and uploads will fail.", maxAttempts);
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        if (poller != null) poller.close();
        if (watchdog != null) watchdog.close();
        if (orchestrator != null) orchestrator.close();
        log.info("Background sync services stopped.");
    }
}
