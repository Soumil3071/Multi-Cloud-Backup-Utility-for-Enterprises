package edu.cool.backup.controller;

import edu.cool.backup.dao.BackupFileDAO;
import edu.cool.backup.dao.RestoreLogDAO;
import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.exception.RestoreFailedException;
import edu.cool.backup.model.BackupFile;
import edu.cool.backup.model.User;
import edu.cool.backup.provider.B2Provider;
import edu.cool.backup.provider.CloudProvider;
import edu.cool.backup.provider.DriveProvider;
import edu.cool.backup.service.RestoreService;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Servlet handling file restoration / disaster recovery requests (Section 9.6).
 * <p>
 * Route: GET /restore?fileId={id}
 * 1. Authenticates user and verifies file ownership.
 * 2. Invokes RestoreService with automatic fallback (B2 -> Google Drive).
 * 3. Streams the restored file bytes directly to the client browser as an attachment.
 * 4. Cleans up temporary restore files from disk.
 * <p>
 * MERN equivalent: Express router `app.get('/api/restore/:id', authMiddleware, downloadHandler)`.
 */
@WebServlet(name = "RestoreServlet", urlPatterns = {"/restore"})
public class RestoreServlet extends HttpServlet {

    private static final Logger log = LoggerFactory.getLogger(RestoreServlet.class);

    private BackupFileDAO backupFileDAO;
    private RestoreService restoreService;

    @Override
    public void init() throws ServletException {
        this.backupFileDAO = new BackupFileDAO();
        SyncJobDAO syncJobDAO = new SyncJobDAO();
        RestoreLogDAO restoreLogDAO = new RestoreLogDAO();

        Map<String, CloudProvider> providers = new HashMap<>();
        try {
            providers.put("B2", new B2Provider());
        } catch (Exception e) {
            log.warn("Could not initialize B2Provider in RestoreServlet: {}", e.getMessage());
        }
        try {
            providers.put("GOOGLE_DRIVE", new DriveProvider());
        } catch (Exception e) {
            log.warn("Could not initialize DriveProvider in RestoreServlet: {}", e.getMessage());
        }

        this.restoreService = new RestoreService(backupFileDAO, syncJobDAO, restoreLogDAO, providers);
        log.info("RestoreServlet initialized with providers: {}", providers.keySet());
    }

    // Constructor for testing / dependency injection
    public RestoreServlet(BackupFileDAO backupFileDAO, RestoreService restoreService) {
        this.backupFileDAO = backupFileDAO;
        this.restoreService = restoreService;
    }

    public RestoreServlet() {
        // default container constructor
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        HttpSession session = req.getSession(false);
        User user = (session != null) ? (User) session.getAttribute("user") : null;
        if (user == null) {
            resp.sendRedirect(req.getContextPath() + "/login?error=" + URLEncoder.encode("Please log in first", StandardCharsets.UTF_8));
            return;
        }

        String fileIdParam = req.getParameter("fileId");
        if (fileIdParam == null || fileIdParam.trim().isEmpty()) {
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing required parameter: fileId");
            return;
        }

        int fileId;
        try {
            fileId = Integer.parseInt(fileIdParam.trim());
        } catch (NumberFormatException e) {
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid fileId parameter: must be integer");
            return;
        }

        Optional<BackupFile> fileOpt;
        try {
            fileOpt = backupFileDAO.findById(fileId);
        } catch (SQLException e) {
            log.error("Database error looking up file #{}: {}", fileId, e.getMessage(), e);
            resp.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Database error looking up file");
            return;
        }

        if (fileOpt.isEmpty()) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND, "Backup file #" + fileId + " not found");
            return;
        }

        BackupFile file = fileOpt.get();
        // Authorization check: User can only download their own files
        if (file.userId() != user.userId()) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied: you do not own file #" + fileId);
            return;
        }

        try {
            if (backupFileDAO.isRemovalPending(fileId)) {
                resp.sendError(HttpServletResponse.SC_CONFLICT, "This backup is pending removal.");
                return;
            }
        } catch (SQLException e) {
            log.error("Could not check removal status for backup #{}", fileId, e);
            resp.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return;
        }

        File tempRestoreDir = new File(System.getProperty("java.io.tmpdir"), "multicloud_restores");
        tempRestoreDir.mkdirs();
        File restoredDest = new File(tempRestoreDir, "restore_" + System.currentTimeMillis() + "_" + file.originalName());

        try {
            restoreService.restoreFile(fileId, restoredDest);

            resp.setContentType("application/octet-stream");
            resp.setContentLengthLong(restoredDest.length());
            String encodedName = URLEncoder.encode(file.originalName(), StandardCharsets.UTF_8).replace("+", "%20");
            resp.setHeader("Content-Disposition", "attachment; filename=\"" + encodedName + "\"");

            try (FileInputStream in = new FileInputStream(restoredDest);
                 OutputStream out = resp.getOutputStream()) {
                byte[] buffer = new byte[8192];
                int bytesRead;
                while ((bytesRead = in.read(buffer)) != -1) {
                    out.write(buffer, 0, bytesRead);
                }
                out.flush();
            }

        } catch (RestoreFailedException e) {
            log.error("Restore failed for file #{}: {}", fileId, e.getMessage(), e);
            resp.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Restore failed from all cloud providers: " + e.getMessage());
        } finally {
            if (restoredDest.exists()) {
                restoredDest.delete();
            }
        }
    }
}

