package edu.cool.backup.controller;

import edu.cool.backup.model.User;
import edu.cool.backup.service.BackupRemovalService;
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
import java.util.UUID;

@WebServlet("/remove")
public class RemoveBackupServlet extends HttpServlet {
    private static final Logger log = LoggerFactory.getLogger(RemoveBackupServlet.class);
    private static final String TOKEN_ATTRIBUTE = "backupRemovalToken";

    static String removalToken(HttpSession session) {
        synchronized (session) {
            String token = (String) session.getAttribute(TOKEN_ATTRIBUTE);
            if (token == null) {
                token = UUID.randomUUID().toString();
                session.setAttribute(TOKEN_ATTRIBUTE, token);
            }
            return token;
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException, ServletException {
        HttpSession session = req.getSession(false);
        User user = session == null ? null : (User) session.getAttribute("user");
        if (user == null) {
            resp.sendRedirect(req.getContextPath() + "/login");
            return;
        }
        if (!removalToken(session).equals(req.getParameter("removalToken"))) {
            resp.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        int fileId;
        try {
            fileId = Integer.parseInt(req.getParameter("fileId"));
            if (fileId < 1) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }

        BackupRemovalService removal = (BackupRemovalService) getServletContext()
                .getAttribute(BackupRemovalService.class.getName());
        if (removal == null) {
            resp.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return;
        }
        try {
            switch (removal.remove(user.userId(), fileId)) {
                case REMOVED -> resp.sendRedirect(req.getContextPath() + "/dashboard?removed=true");
                case NOT_FOUND -> resp.sendError(HttpServletResponse.SC_NOT_FOUND);
                case BUSY -> showError(req, resp, "This backup is busy. Wait for the current operation to finish, then try again.");
                case INCOMPLETE -> showError(req, resp, "CloudVault could not finish removing this backup. The row remains available so you can retry.");
            }
        } catch (SQLException e) {
            log.error("Database error removing backup #{}", fileId, e);
            showError(req, resp, "CloudVault could not finish removing this backup. Check the dashboard before trying again.");
        }
    }

    private void showError(HttpServletRequest req, HttpServletResponse resp, String message)
            throws ServletException, IOException {
        req.setAttribute("errorMessage", message);
        req.getRequestDispatcher("/dashboard").forward(req, resp);
    }
}
