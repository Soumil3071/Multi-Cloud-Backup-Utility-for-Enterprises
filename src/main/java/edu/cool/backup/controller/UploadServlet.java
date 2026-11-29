package edu.cool.backup.controller;

import edu.cool.backup.dao.BackupFileDAO;
import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.exception.BackupException;
import edu.cool.backup.model.BackupFile;
import edu.cool.backup.model.User;
import edu.cool.backup.service.FileValidator;
import edu.cool.backup.util.ChecksumUtil;
import edu.cool.backup.util.ConfigLoader;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Part;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.sql.SQLException;
import java.util.UUID;

/**
 * Handles multipart file uploads, runs FileValidator, stages the file,
 * computes MD5 checksum, and inserts rows into MySQL (1 backup_files + 2 sync_jobs).
 * Section 5.2 (Flow A: Upload and sync).
 * MERN equivalent: POST /api/upload with Multer middleware.
 */
@WebServlet("/upload")
@MultipartConfig(
        fileSizeThreshold = 1024 * 1024,        // 1 MB memory threshold before disk spool
        maxFileSize = 50 * 1024 * 1024,          // 50 MB hard limit (validation applies custom limit)
        maxRequestSize = 60 * 1024 * 1024
)
public class UploadServlet extends HttpServlet {

    private static final Logger log = LoggerFactory.getLogger(UploadServlet.class);

    private final FileValidator validator = new FileValidator();
    private final BackupFileDAO backupFileDAO = new BackupFileDAO();
    private final SyncJobDAO syncJobDAO = new SyncJobDAO();

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        User user = (User) req.getSession().getAttribute("user");
        if (user == null) {
            resp.sendRedirect(req.getContextPath() + "/login");
            return;
        }

        Part filePart = req.getPart("file");
        if (filePart == null || filePart.getSize() == 0) {
            handleError(req, resp, "Please select a file to upload.");
            return;
        }

        String submittedName = filePart.getSubmittedFileName();
        String safeName = FileValidator.safeName(submittedName);
        long fileSize = filePart.getSize();

        log.info("Received upload request from user #{} for file '{}' ({} bytes)", user.userId(), safeName, fileSize);

        // 1. Validation (size limit, extension allow-list)
        try {
            validator.validate(safeName, fileSize);
        } catch (BackupException e) {
            log.warn("File validation failed for '{}': {}", safeName, e.getMessage());
            handleError(req, resp, e.getMessage());
            return;
        }

        // 2. Stage the file locally
        String stagingDirPath = ConfigLoader.get("STAGING_DIR", "./staging");
        File stagingDir = new File(stagingDirPath);
        if (!stagingDir.exists()) {
            stagingDir.mkdirs();
        }

        String storedName = UUID.randomUUID().toString() + "_" + safeName;
        File stagedFile = new File(stagingDir, storedName);

        try (InputStream in = filePart.getInputStream()) {
            Files.copy(in, stagedFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }

        // 3. Compute local MD5 checksum
        String md5Hex;
        try {
            md5Hex = ChecksumUtil.md5Hex(stagedFile);
            log.info("Staged file '{}' (MD5: {})", stagedFile.getAbsolutePath(), md5Hex);
        } catch (IOException e) {
            stagedFile.delete();
            log.error("Failed to compute MD5 for staged file: {}", e.getMessage(), e);
            handleError(req, resp, "Failed to compute file checksum.");
            return;
        }

        // 4. Insert database records (1 backup_files + 2 sync_jobs)
        try {
            BackupFile backup = backupFileDAO.insert(
                    user.userId(),
                    safeName,
                    storedName,
                    fileSize,
                    md5Hex,
                    stagedFile.getAbsolutePath()
            );

            // Create 2 PENDING sync jobs: Provider A (B2) and Provider B (GOOGLE_DRIVE)
            syncJobDAO.createJob(backup.fileId(), "B2");
            syncJobDAO.createJob(backup.fileId(), "GOOGLE_DRIVE");

            log.info("Successfully registered backup #{} with 2 PENDING sync jobs.", backup.fileId());

            resp.sendRedirect(req.getContextPath() + "/dashboard?uploaded=true");
        } catch (SQLException e) {
            stagedFile.delete();
            log.error("Database error creating backup records: {}", e.getMessage(), e);
            handleError(req, resp, "Database error recording backup file.");
        }
    }

    private void handleError(HttpServletRequest req, HttpServletResponse resp, String errorMsg)
            throws ServletException, IOException {
        req.setAttribute("errorMessage", errorMsg);
        // Forward through DashboardServlet so the file list and stats are loaded with the error.
        req.getRequestDispatcher("/dashboard").forward(req, resp);
    }
}

