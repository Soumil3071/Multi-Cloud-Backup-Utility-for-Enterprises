package edu.cool.backup.controller;

import edu.cool.backup.dao.BackupFileDAO;
import edu.cool.backup.dao.RestoreLogDAO;
import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.model.BackupFile;
import edu.cool.backup.model.RestoreLog;
import edu.cool.backup.model.SyncJob;
import edu.cool.backup.model.User;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Controller for the main application dashboard (Section 11).
 * Route: GET /dashboard
 * Loads user files, per-provider sync statuses, and renders dashboard.jsp.
 */
@WebServlet(name = "DashboardServlet", urlPatterns = {"/dashboard", ""})
public class DashboardServlet extends HttpServlet {

    private static final Logger log = LoggerFactory.getLogger(DashboardServlet.class);

    private final BackupFileDAO backupFileDAO;
    private final SyncJobDAO syncJobDAO;
    private final RestoreLogDAO restoreLogDAO;

    public DashboardServlet() {
        this(new BackupFileDAO(), new SyncJobDAO(), new RestoreLogDAO());
    }

    public DashboardServlet(BackupFileDAO backupFileDAO, SyncJobDAO syncJobDAO, RestoreLogDAO restoreLogDAO) {
        this.backupFileDAO = backupFileDAO;
        this.syncJobDAO = syncJobDAO;
        this.restoreLogDAO = restoreLogDAO;
    }

    /**
     * Handles forwards from POST endpoints (e.g. UploadServlet validation errors) so the
     * dashboard still renders the user's files alongside the error banner.
     */
    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        doGet(req, resp);
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        HttpSession session = req.getSession(false);
        User user = (session != null) ? (User) session.getAttribute("user") : null;
        if (user == null) {
            resp.sendRedirect(req.getContextPath() + "/login");
            return;
        }

        try {
            List<BackupFile> files = backupFileDAO.findByUserId(user.userId());
            Set<Integer> removalIds = backupFileDAO.findRemovalIds(user.userId());
            Map<Integer, List<SyncJob>> jobsByFileId = new HashMap<>();
            Map<Integer, List<RestoreLog>> logsByFileId = new HashMap<>();

            int healthyCount = 0;
            int b2Healthy = 0;
            int driveHealthy = 0;

            for (BackupFile f : files) {
                List<SyncJob> jobs = syncJobDAO.findByFileId(f.fileId());
                jobsByFileId.put(f.fileId(), jobs);

                boolean b2Success = jobs.stream().anyMatch(j -> "B2".equalsIgnoreCase(j.provider()) && j.status() == SyncJob.SyncStatus.SUCCESS);
                boolean driveSuccess = jobs.stream().anyMatch(j -> "GOOGLE_DRIVE".equalsIgnoreCase(j.provider()) && j.status() == SyncJob.SyncStatus.SUCCESS);

                if (!removalIds.contains(f.fileId())) {
                    if (b2Success) b2Healthy++;
                    if (driveSuccess) driveHealthy++;
                    if (b2Success && driveSuccess) healthyCount++;
                }

                List<RestoreLog> logs = restoreLogDAO.findByFileId(f.fileId());
                logsByFileId.put(f.fileId(), logs);
            }

            req.setAttribute("files", files);
            req.setAttribute("removalIds", removalIds);
            req.setAttribute("removalToken", RemoveBackupServlet.removalToken(session));
            req.setAttribute("jobsByFileId", jobsByFileId);
            req.setAttribute("logsByFileId", logsByFileId);
            req.setAttribute("totalFiles", files.size());
            req.setAttribute("healthyCount", healthyCount);
            req.setAttribute("b2Healthy", b2Healthy);
            req.setAttribute("driveHealthy", driveHealthy);

            req.getRequestDispatcher("/dashboard.jsp").forward(req, resp);

        } catch (SQLException e) {
            log.error("Database error preparing dashboard: {}", e.getMessage(), e);
            req.setAttribute("errorMessage", "Error loading backup records from database.");
            req.getRequestDispatcher("/dashboard.jsp").forward(req, resp);
        }
    }
}

