package edu.cool.backup;

import edu.cool.backup.controller.StatusApiServlet;
import edu.cool.backup.dao.BackupFileDAO;
import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.dao.UserDAO;
import edu.cool.backup.model.BackupFile;
import edu.cool.backup.model.SyncJob;
import edu.cool.backup.model.User;
import edu.cool.backup.util.DbConnectionManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Phase 11 Verification Test: Status API & Dashboard JSON responses.
 * Verifies:
 * 1. GET /api/status returns valid JSON structure with summary counts and file list.
 * 2. Unauthenticated calls return HTTP 401.
 * 3. POST /api/retry resets failed jobs back to PENDING.
 */
@DisplayName("Phase 11: Status API & Dashboard Tests")
public class Phase11DashboardStatusTest {

    private static User testUser;
    private static BackupFileDAO fileDAO;
    private static SyncJobDAO syncJobDAO;

    @BeforeAll
    static void setUp() throws Exception {
        DbConnectionManager.initSchema();
        UserDAO userDAO = new UserDAO();
        fileDAO = new BackupFileDAO();
        syncJobDAO = new SyncJobDAO();

        String email = "dash_test_" + UUID.randomUUID().toString().substring(0, 8) + "@test.com";
        testUser = userDAO.register("Dashboard Tester", email, "Password123!");
    }

    @AfterAll
    static void tearDown() throws Exception {
        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM users WHERE user_id = ?")) {
            ps.setInt(1, testUser.userId());
            ps.executeUpdate();
        }
    }

    @Test
    @DisplayName("GET /api/status returns summary statistics and user files as JSON")
    void testStatusApiReturnsJson() throws Exception {
        // Create 1 file with B2=SUCCESS, GOOGLE_DRIVE=PENDING
        BackupFile file = fileDAO.insert(testUser.userId(), "status_test.pdf", "stored_status_test.pdf",
                4096L, "d41d8cd98f00b204e9800998ecf8427e", null);
        syncJobDAO.createJob(file.fileId(), "B2");
        syncJobDAO.createJob(file.fileId(), "GOOGLE_DRIVE");
        syncJobDAO.markSuccess(file.fileId(), "B2", "remote-b2-status");

        StatusApiServlet servlet = new StatusApiServlet(fileDAO, syncJobDAO);

        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        HttpSession session = mock(HttpSession.class);

        when(request.getMethod()).thenReturn("GET");
        when(request.getSession(false)).thenReturn(session);
        when(session.getAttribute("user")).thenReturn(testUser);

        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        when(response.getWriter()).thenReturn(pw);

        servlet.service(request, response);

        String jsonResponse = sw.toString();
        assertTrue(jsonResponse.contains("\"totalFiles\":"), "JSON should contain totalFiles");
        assertTrue(jsonResponse.contains("\"b2SuccessCount\":"), "JSON should contain b2SuccessCount");
        assertTrue(jsonResponse.contains("status_test.pdf"), "JSON should contain file originalName");
        assertTrue(jsonResponse.contains("\"provider\":\"B2\""), "JSON should contain B2 provider");
        assertTrue(jsonResponse.contains("\"status\":\"SUCCESS\""), "JSON should report B2 status as SUCCESS");
    }

    @Test
    @DisplayName("GET /api/status returns 401 when user is not logged in")
    void testStatusApiUnauthorizedWithoutSession() throws Exception {
        StatusApiServlet servlet = new StatusApiServlet(fileDAO, syncJobDAO);

        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);

        when(request.getMethod()).thenReturn("GET");
        when(request.getSession(false)).thenReturn(null);

        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        when(response.getWriter()).thenReturn(pw);

        servlet.service(request, response);

        verify(response).setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        assertTrue(sw.toString().contains("Unauthorized"));
    }

    @Test
    @DisplayName("POST /api/retry resets failed job back to PENDING")
    void testRetryResetsJob() throws Exception {
        BackupFile file = fileDAO.insert(testUser.userId(), "retry_test.txt", "stored_retry.txt",
                1024L, "d41d8cd98f00b204e9800998ecf8427e", null);
        SyncJob job = syncJobDAO.createJob(file.fileId(), "GOOGLE_DRIVE");
        syncJobDAO.markFailed(file.fileId(), "GOOGLE_DRIVE");

        assertEquals(SyncJob.SyncStatus.FAILED, syncJobDAO.findById(job.jobId()).get().status());

        StatusApiServlet servlet = new StatusApiServlet(fileDAO, syncJobDAO);

        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        HttpSession session = mock(HttpSession.class);

        when(request.getMethod()).thenReturn("POST");
        when(request.getSession(false)).thenReturn(session);
        when(session.getAttribute("user")).thenReturn(testUser);
        when(request.getParameter("jobId")).thenReturn(String.valueOf(job.jobId()));

        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        when(response.getWriter()).thenReturn(pw);

        servlet.service(request, response);

        verify(response).setStatus(HttpServletResponse.SC_OK);
        assertTrue(sw.toString().contains("\"success\": true"));

        // Verify status in DB transitioned to PENDING
        assertEquals(SyncJob.SyncStatus.PENDING, syncJobDAO.findById(job.jobId()).get().status());
    }
}
