package edu.cool.backup.service;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
        orchestrator = new SyncOrchestrator();
        poller = new JobPoller(orchestrator);
        poller.start(2000);
        watchdog = new Watchdog();
        watchdog.start(30);
        log.info("Background sync services started (JobPoller, Watchdog).");
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        if (poller != null) poller.close();
        if (watchdog != null) watchdog.close();
        if (orchestrator != null) orchestrator.close();
        log.info("Background sync services stopped.");
    }
}
