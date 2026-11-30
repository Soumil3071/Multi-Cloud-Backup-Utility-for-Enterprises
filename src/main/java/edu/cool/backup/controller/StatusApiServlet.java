package edu.cool.backup.controller;

import edu.cool.backup.dao.BackupFileDAO;
import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.model.BackupFile;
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
import java.io.PrintWriter;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;

/**
 * REST-like Status API serving JSON responses for frontend auto-polling (Section 11.4).
 * <p>
 * Routes:
 * - GET /api/status : Returns JSON summary metrics (total files, healthy count, provider breakdown)
 *                     and detailed file list with per-provider sync statuses.
 * - POST /api/retry?jobId=X : Manually resets a FAILED job back to PENDING.
 * <p>
 * Returns purely application/json (never HTML).
 * MERN equivalent: Express REST controller `res.json({ files, summary })`.
 */
@WebServlet(name = "StatusApiServlet", urlPatterns = {"/api/status", "/api/retry"})
public class StatusApiServlet extends HttpServlet {

    private static final Logger log = LoggerFactory.getLogger(StatusApiServlet.class);

    private final BackupFileDAO backupFileDAO;
    private final SyncJobDAO syncJobDAO;

    public StatusApiServlet() {
        this(new BackupFileDAO(), new SyncJobDAO());
    }

    public StatusApiServlet(BackupFileDAO backupFileDAO, SyncJobDAO syncJobDAO) {
        this.backupFileDAO = backupFileDAO;
        this.syncJobDAO = syncJobDAO;
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");

        HttpSession session = req.getSession(false);
        User user = (session != null) ? (User) session.getAttribute("user") : null;
        if (user == null) {
            resp.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            resp.getWriter().write("{\"error\": \"Unauthorized: please log in\"}");
            return;
        }

        try {
            List<BackupFile> userFiles = backupFileDAO.findByUserId(user.userId());
            Set<Integer> removalIds = backupFileDAO.findRemovalIds(user.userId());

            int totalFiles = userFiles.size();
            int healthyFiles = 0;
            int b2SuccessCount = 0;
            int driveSuccessCount = 0;

            StringBuilder filesJson = new StringBuilder("[");

            for (int i = 0; i < userFiles.size(); i++) {
                BackupFile file = userFiles.get(i);
                boolean removalPending = removalIds.contains(file.fileId());
                List<SyncJob> jobs = syncJobDAO.findByFileId(file.fileId());

                boolean b2Ok = false;
                boolean driveOk = false;
                StringBuilder jobsJson = new StringBuilder("[");

                for (int j = 0; j < jobs.size(); j++) {
                    SyncJob job = jobs.get(j);
                    if (!removalPending && "B2".equalsIgnoreCase(job.provider()) && job.status() == SyncJob.SyncStatus.SUCCESS) {
                        b2Ok = true;
                        b2SuccessCount++;
                    }
                    if (!removalPending && "GOOGLE_DRIVE".equalsIgnoreCase(job.provider()) && job.status() == SyncJob.SyncStatus.SUCCESS) {
                        driveOk = true;
                        driveSuccessCount++;
                    }

                    jobsJson.append("{")
                            .append("\"jobId\":").append(job.jobId()).append(",")
                            .append("\"provider\":").append(escapeJson(job.provider())).append(",")
                            .append("\"status\":").append(escapeJson(job.status().name())).append(",")
                            .append("\"attempts\":").append(job.attempts()).append(",")
                            .append("\"lastError\":").append(escapeJson(job.lastError())).append(",")
                            .append("\"lastSyncedAt\":").append(escapeJson(job.lastSyncedAt() != null ? job.lastSyncedAt().toString() : null))
                            .append("}");

                    if (j < jobs.size() - 1) {
                        jobsJson.append(",");
                    }
                }
                jobsJson.append("]");

                if (b2Ok && driveOk) {
                    healthyFiles++;
                }

                if (i > 0) {
                    filesJson.append(",");
                }

                filesJson.append("{")
                        .append("\"fileId\":").append(file.fileId()).append(",")
                        .append("\"originalName\":").append(escapeJson(file.originalName())).append(",")
                        .append("\"sizeBytes\":").append(file.sizeBytes()).append(",")
                        .append("\"md5Hex\":").append(escapeJson(file.md5Hex())).append(",")
                        .append("\"stagingPath\":").append(escapeJson(file.stagingPath())).append(",")
                        .append("\"createdAt\":").append(escapeJson(file.createdAt() != null ? file.createdAt().toString() : null)).append(",")
                        .append("\"isHealthy\":").append(b2Ok && driveOk).append(",")
                        .append("\"removalPending\":").append(removalPending).append(",")
                        .append("\"jobs\":").append(jobsJson)
                        .append("}");
            }
            filesJson.append("]");

            PrintWriter out = resp.getWriter();
            out.print("{");
            out.print("\"totalFiles\":" + totalFiles + ",");
            out.print("\"healthyFiles\":" + healthyFiles + ",");
            out.print("\"b2SuccessCount\":" + b2SuccessCount + ",");
            out.print("\"driveSuccessCount\":" + driveSuccessCount + ",");
            out.print("\"files\":" + filesJson);
            out.print("}");
            out.flush();

        } catch (SQLException e) {
            log.error("Database error retrieving status API data: {}", e.getMessage(), e);
            resp.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            resp.getWriter().write("{\"error\": \"Database error loading status\"}");
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws ServletException, IOException {
        resp.setContentType("application/json");
        resp.setCharacterEncoding("UTF-8");

        HttpSession session = req.getSession(false);
        User user = (session != null) ? (User) session.getAttribute("user") : null;
        if (user == null) {
            resp.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            resp.getWriter().write("{\"error\": \"Unauthorized: please log in\"}");
            return;
        }

        String jobIdParam = req.getParameter("jobId");
        if (jobIdParam == null || jobIdParam.trim().isEmpty()) {
            resp.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            resp.getWriter().write("{\"error\": \"Missing jobId parameter\"}");
            return;
        }

        try {
            int jobId = Integer.parseInt(jobIdParam.trim());
            var jobOpt = syncJobDAO.findById(jobId);
            if (jobOpt.isEmpty()) {
                resp.setStatus(HttpServletResponse.SC_NOT_FOUND);
                resp.getWriter().write("{\"error\": \"Sync job not found\"}");
                return;
            }

            var job = jobOpt.get();
            var fileOpt = backupFileDAO.findById(job.fileId());
            if (fileOpt.isEmpty() || fileOpt.get().userId() != user.userId()) {
                resp.setStatus(HttpServletResponse.SC_FORBIDDEN);
                resp.getWriter().write("{\"error\": \"Access denied: not your job\"}");
                return;
            }

            if (!syncJobDAO.resetJobForManualRetry(jobId)) {
                resp.setStatus(HttpServletResponse.SC_CONFLICT);
                resp.getWriter().write("{\"error\": \"This transfer is no longer eligible for retry.\"}");
                return;
            }
            log.info("User #{} manually requested retry for job #{}", user.userId(), jobId);

            resp.setStatus(HttpServletResponse.SC_OK);
            resp.getWriter().write("{\"success\": true, \"message\": \"Job reset to PENDING for retry\"}");

        } catch (NumberFormatException e) {
            resp.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            resp.getWriter().write("{\"error\": \"Invalid jobId format\"}");
        } catch (SQLException e) {
            log.error("Database error retrying job: {}", e.getMessage(), e);
            resp.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            resp.getWriter().write("{\"error\": \"Database error resetting job\"}");
        }
    }

    private static String escapeJson(String s) {
        if (s == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < ' ') {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append("\"");
        return sb.toString();
    }
}

