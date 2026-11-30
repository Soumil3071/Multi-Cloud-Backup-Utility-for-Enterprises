<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ page import="edu.cool.backup.model.User,edu.cool.backup.model.BackupFile,edu.cool.backup.model.SyncJob,edu.cool.backup.model.RestoreLog" %>
<%@ page import="edu.cool.backup.service.FileValidator" %>
<%@ page import="java.util.List,java.util.Map,java.util.Locale,java.util.Objects,java.util.stream.Collectors" %>
<%@ include file="/WEB-INF/html-escape.jspf" %>
<%!
    private String fileSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024) return String.format(Locale.ROOT, "%.2f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format(Locale.ROOT, "%.2f MB", bytes / (1024.0 * 1024));
        return String.format(Locale.ROOT, "%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }
%>
<%
    User currentUser = (User) session.getAttribute("user");
    if (currentUser == null) {
        response.sendRedirect(request.getContextPath() + "/login");
        return;
    }

    String context = request.getContextPath();
    List<BackupFile> loadedFiles = (List<BackupFile>) request.getAttribute("files");
    List<BackupFile> files = loadedFiles == null ? List.of() : loadedFiles;
    Map<Integer, List<SyncJob>> jobs = (Map<Integer, List<SyncJob>>) request.getAttribute("jobsByFileId");
    Map<Integer, List<RestoreLog>> audits = (Map<Integer, List<RestoreLog>>) request.getAttribute("logsByFileId");
    int healthy = Objects.requireNonNullElse((Integer) request.getAttribute("healthyCount"), 0);
    int b2 = Objects.requireNonNullElse((Integer) request.getAttribute("b2Healthy"), 0);
    int drive = Objects.requireNonNullElse((Integer) request.getAttribute("driveHealthy"), 0);
    long attention = jobs == null ? 0 : jobs.values().stream()
            .filter(fileJobs -> fileJobs.stream().anyMatch(job -> job.status() == SyncJob.SyncStatus.FAILED))
            .count();
    long logicalBytes = files.stream().mapToLong(BackupFile::sizeBytes).sum();

    FileValidator uploadPolicy = new FileValidator();
    List<String> extensions = uploadPolicy.getAllowedExtensions().stream().sorted().toList();
    String accept = extensions.stream().map(ext -> "." + ext).collect(Collectors.joining(","));
    String error = (String) request.getAttribute("errorMessage");
%>
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Backup Ledger | CloudVault</title>
    <link rel="stylesheet" href="<%= context %>/css/style.css?v=4">
    <script src="<%= context %>/js/dashboard.js?v=4" defer></script>
</head>
<body>
<main class="wrap">
    <div class="page-heading">
        <h1>Backup ledger</h1>
        <p>Monitor cloud replication, inspect checksums, and recover your files.</p>
    </div>

    <% if (error != null) { %>
        <div class="alert alert-error" role="alert"><%= html(error) %></div>
    <% } else if ("true".equals(request.getParameter("uploaded"))) { %>
        <div class="alert alert-success" role="status">File staged. Cloud synchronization is in progress.</div>
    <% } %>

    <div class="app-panel" id="backup-ledger"
         data-dashboard-url="<%= context %>/dashboard" data-retry-url="<%= context %>/api/retry">
        <header class="app-header">
            <%@ include file="/WEB-INF/cloudvault-brand.jspf" %>
            <div class="user-badge">
                <span class="user-meta"><%= html(currentUser.email()) %></span>
                <a class="btn btn-secondary btn-sm" href="<%= context %>/logout">Sign out</a>
            </div>
        </header>

        <dl class="ledger-strip" id="ledger-metrics" data-loaded="<%= loadedFiles != null %>" aria-label="Backup metrics">
            <div class="ledger-cell">
                <dt>Total backups</dt>
                <dd class="ledger-value"><%= files.size() %></dd>
                <dd class="ledger-description"><%= fileSize(logicalBytes) %> total logical storage</dd>
            </div>
            <div class="ledger-cell">
                <dt>Fully replicated</dt>
                <dd class="ledger-value text-success"><%= healthy %></dd>
                <dd class="ledger-description">Copies confirmed in B2 &amp; Drive</dd>
            </div>
            <div class="ledger-cell">
                <dt>Needs attention</dt>
                <dd class="ledger-value<%= attention > 0 ? " text-danger" : "" %>"><%= attention %></dd>
                <dd class="ledger-description">Files with a failed transfer</dd>
            </div>
            <div class="ledger-cell">
                <dt>Provider copies</dt>
                <dd class="ledger-value"><%= b2 %> / <%= drive %></dd>
                <dd class="ledger-description">Backblaze B2 / Google Drive</dd>
            </div>
        </dl>

        <form action="<%= context %>/upload" method="post" enctype="multipart/form-data" class="ingress-bar" id="backup-upload">
            <div class="ingress-drop" id="file-drop">
                <input type="file" id="backup-file" name="file" class="visually-hidden file-input" accept="<%= html(accept) %>" required>
                <label for="backup-file" class="ingress-label">
                    <span class="ingress-hint"><strong>Select or drop a file to stage</strong> <span id="file-selection"></span></span>
                    <span class="ingress-policy">Max <%= uploadPolicy.getMaxBytes() / (1024 * 1024) %> MB · <%= html(String.join(", ", extensions)) %></span>
                </label>
            </div>
            <button class="btn btn-primary" type="submit">Stage file</button>
        </form>
        <div class="operation-message" id="operation-message" role="status" hidden></div>

        <div class="table-scroll" role="region" aria-label="Backup dispatch log" tabindex="0">
            <table class="log-table">
                <thead>
                    <tr>
                        <th scope="col">File metadata</th>
                        <th scope="col">Size</th>
                        <th scope="col">Backblaze B2</th>
                        <th scope="col">Google Drive</th>
                        <th scope="col">Staging disk</th>
                        <th scope="col">Disaster recovery</th>
                    </tr>
                </thead>
                <tbody id="dispatch-body">
                    <% for (BackupFile file : files) {
                        List<SyncJob> fileJobs = jobs.getOrDefault(file.fileId(), List.of());
                        SyncJob b2Job = null;
                        SyncJob driveJob = null;
                        for (SyncJob job : fileJobs) {
                            if ("B2".equalsIgnoreCase(job.provider())) b2Job = job;
                            if ("GOOGLE_DRIVE".equalsIgnoreCase(job.provider())) driveJob = job;
                        }
                        List<RestoreLog> logs = audits.getOrDefault(file.fileId(), List.of());
                        RestoreLog latest = logs.isEmpty() ? null : logs.get(0);
                        boolean b2Ready = b2Job != null && b2Job.status() == SyncJob.SyncStatus.SUCCESS;
                        boolean driveReady = driveJob != null && driveJob.status() == SyncJob.SyncStatus.SUCCESS;
                        boolean failed = (b2Job != null && b2Job.status() == SyncJob.SyncStatus.FAILED)
                                || (driveJob != null && driveJob.status() == SyncJob.SyncStatus.FAILED);
                        String staging = file.hasStagingCopy() ? "Staged" : file.stagingPath() != null ? "Missing"
                                : b2Ready && driveReady ? "Purged" : "Unavailable";
                    %>
                    <tr id="file-row-<%= file.fileId() %>" class="<%= failed ? "row-failed" : "" %>">
                        <th scope="row" class="file-cell">
                            <span class="file-name"><%= html(file.originalName()) %></span>
                            <span class="file-hash">MD5 <%= html(file.md5Hex()) %></span>
                            <span class="file-date"><%= file.createdAt() == null ? "" : html(file.createdAt().toLocalDateTime().withNano(0).toString().replace('T', ' ')) %></span>
                        </th>
                        <td class="cell-mono"><%= fileSize(file.sizeBytes()) %></td>
                        <% for (SyncJob job : new SyncJob[] { b2Job, driveJob }) {
                            SyncJob.SyncStatus status = job == null ? SyncJob.SyncStatus.PENDING : job.status();
                            String label = status == SyncJob.SyncStatus.SUCCESS ? "Verified" : status.name();
                            String provider = job != null && "B2".equalsIgnoreCase(job.provider()) ? "Backblaze B2" : "Google Drive";
                        %>
                        <td>
                            <span class="chip chip-<%= status.name().toLowerCase(Locale.ROOT) %>"><%= label %></span>
                            <% if (status == SyncJob.SyncStatus.FAILED) { %>
                                <button class="btn btn-secondary btn-sm retry-button" type="button"
                                        data-retry-job="<%= job.jobId() %>" aria-label="Retry <%= provider %> transfer for <%= html(file.originalName()) %>">Retry</button>
                            <% } %>
                        </td>
                        <% } %>
                        <td class="cell-mono<%= "Missing".equals(staging) ? " text-danger" : "" %>"><%= staging %></td>
                        <td class="recovery-cell">
                            <% if (b2Ready || driveReady) { %>
                                <a class="btn btn-secondary btn-sm" href="<%= context %>/restore?fileId=<%= file.fileId() %>"
                                   aria-label="Restore <%= html(file.originalName()) %>">Restore</a>
                            <% } else { %>
                                <span class="cell-mono">Awaiting a copy</span>
                            <% } %>
                            <% if (latest != null) { %>
                                <span class="restore-audit">Last restore: <%= latest.outcome() == RestoreLog.RestoreOutcome.SUCCESS ? "Succeeded" : "Failed" %>
                                    · <%= "GOOGLE_DRIVE".equals(latest.provider()) ? "Google Drive" : "B2".equals(latest.provider()) ? "Backblaze B2" : html(latest.provider()) %><%= latest.usedFallback() ? " (fallback)" : "" %></span>
                            <% } %>
                        </td>
                    </tr>
                    <% } %>
                    <% if (files.isEmpty()) { %>
                    <tr id="empty-row">
                        <td colspan="6" class="empty-state">
                            <div class="empty-message">
                                <% if (loadedFiles == null) { %>
                                    Backup records are currently unavailable.
                                <% } else { %>
                                    <strong>No backups yet</strong>
                                    <span>Stage a file above or add one to your watched folder.</span>
                                <% } %>
                            </div>
                        </td>
                    </tr>
                    <% } %>
                </tbody>
            </table>
        </div>

        <footer class="ledger-footer">
            <span>MD5 integrity verification</span>
            <span id="refresh-status"></span>
        </footer>
    </div>
</main>
</body>
</html>
