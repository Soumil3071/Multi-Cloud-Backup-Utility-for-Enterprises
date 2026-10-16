package edu.cool.backup.service;

import edu.cool.backup.dao.BackupFileDAO;
import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.exception.BackupException;
import edu.cool.backup.model.BackupFile;
import edu.cool.backup.util.ChecksumUtil;
import edu.cool.backup.util.ConfigLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Background folder watcher using java.nio.file.WatchService.
 * Monitors a designated folder on disk and automatically ingests new files.
 * MERN equivalent: chokidar folder watcher.
 */
public class LocalFolderWatcher implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(LocalFolderWatcher.class);

    private final Path watchedDir;
    private final int userId;
    private final FileValidator validator;
    private final BackupFileDAO backupFileDAO;
    private final SyncJobDAO syncJobDAO;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private WatchService watchService;
    private Thread workerThread;

    public LocalFolderWatcher(Path watchedDir, int userId) {
        this.watchedDir = watchedDir;
        this.userId = userId;
        this.validator = new FileValidator();
        this.backupFileDAO = new BackupFileDAO();
        this.syncJobDAO = new SyncJobDAO();
    }

    /**
     * Starts the watcher service in a background daemon thread.
     */
    public synchronized void start() throws IOException {
        if (running.get()) {
            return;
        }

        if (!Files.exists(watchedDir)) {
            Files.createDirectories(watchedDir);
        }

        this.watchService = FileSystems.getDefault().newWatchService();
        watchedDir.register(watchService, StandardWatchEventKinds.ENTRY_CREATE);

        running.set(true);
        workerThread = new Thread(this, "LocalFolderWatcher-" + watchedDir.getFileName());
        workerThread.setDaemon(true);
        workerThread.start();

        log.info("Started LocalFolderWatcher for user #{} monitoring '{}'", userId, watchedDir.toAbsolutePath());
    }

    /**
     * Stops the watcher thread gracefully.
     */
    public synchronized void stop() {
        if (!running.get()) {
            return;
        }
        running.set(false);
        try {
            if (watchService != null) {
                watchService.close();
            }
        } catch (IOException e) {
            log.warn("Error closing WatchService: {}", e.getMessage());
        }
        if (workerThread != null) {
            workerThread.interrupt();
        }
        log.info("Stopped LocalFolderWatcher for directory '{}'", watchedDir);
    }

    @Override
    public void run() {
        while (running.get() && !Thread.currentThread().isInterrupted()) {
            WatchKey key;
            try {
                key = watchService.take();
            } catch (InterruptedException | ClosedWatchServiceException e) {
                break;
            }

            for (WatchEvent<?> event : key.pollEvents()) {
                if (event.kind() == StandardWatchEventKinds.OVERFLOW) {
                    continue;
                }

                @SuppressWarnings("unchecked")
                WatchEvent<Path> ev = (WatchEvent<Path>) event;
                Path filename = ev.context();
                Path fullPath = watchedDir.resolve(filename);

                // Process newly detected file
                processNewFile(fullPath.toFile());
            }

            boolean valid = key.reset();
            if (!valid) {
                log.warn("WatchKey is no longer valid; stopping watcher for '{}'", watchedDir);
                break;
            }
        }
    }

    /**
     * Ingests a new file detected in the watched folder.
     */
    public void processNewFile(File file) {
        if (!file.exists() || !file.isFile()) {
            return;
        }

        // Section 16.1 pitfall: Wait briefly until file write stream closes
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }

        String safeName = FileValidator.safeName(file.getName());
        long size = file.length();

        try {
            // 1. Validate
            validator.validate(safeName, size);

            // 2. Stage copy into STAGING_DIR
            String stagingDirPath = ConfigLoader.get("STAGING_DIR", "./staging");
            File stagingDir = new File(stagingDirPath);
            if (!stagingDir.exists()) {
                stagingDir.mkdirs();
            }

            String storedName = UUID.randomUUID().toString() + "_" + safeName;
            File stagedCopy = new File(stagingDir, storedName);
            Files.copy(file.toPath(), stagedCopy.toPath(), StandardCopyOption.REPLACE_EXISTING);

            // 3. Compute MD5
            String md5 = ChecksumUtil.md5Hex(stagedCopy);

            // 4. Record in database (1 backup_file + 2 sync_jobs)
            BackupFile backup = backupFileDAO.insert(userId, safeName, storedName, size, md5, stagedCopy.getAbsolutePath());
            syncJobDAO.createJob(backup.fileId(), "B2");
            syncJobDAO.createJob(backup.fileId(), "GOOGLE_DRIVE");

            log.info("LocalFolderWatcher auto-enqueued backup #{} ('{}') from watched directory.",
                    backup.fileId(), safeName);
        } catch (BackupException | IOException | SQLException e) {
            log.error("LocalFolderWatcher error processing file '{}': {}", file.getName(), e.getMessage());
        }
    }

    public boolean isRunning() {
        return running.get();
    }
}

