<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ page import="edu.cool.backup.model.User" %>
<%@ page import="edu.cool.backup.model.BackupFile" %>
<%@ page import="edu.cool.backup.model.SyncJob" %>
<%@ page import="edu.cool.backup.model.RestoreLog" %>
<%@ page import="java.util.List" %>
<%@ page import="java.util.Map" %>
<%
    User currentUser = (User) session.getAttribute("user");
    if (currentUser == null) {
        response.sendRedirect(request.getContextPath() + "/login");
        return;
    }

    List<BackupFile> files = (List<BackupFile>) request.getAttribute("files");
    Map<Integer, List<SyncJob>> jobsByFileId = (Map<Integer, List<SyncJob>>) request.getAttribute("jobsByFileId");
    Map<Integer, List<RestoreLog>> logsByFileId = (Map<Integer, List<RestoreLog>>) request.getAttribute("logsByFileId");

    Integer totalFiles = (Integer) request.getAttribute("totalFiles");
    Integer healthyCount = (Integer) request.getAttribute("healthyCount");
    Integer b2Healthy = (Integer) request.getAttribute("b2Healthy");
    Integer driveHealthy = (Integer) request.getAttribute("driveHealthy");

    String errorMsg = (String) request.getAttribute("errorMessage");
    String uploaded = request.getParameter("uploaded");
%>
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Dashboard - Multi-Cloud Backup Utility</title>
    <link rel="stylesheet" href="<%= request.getContextPath() %>/css/style.css?v=3">
</head>
<body>

    <!-- Navigation Header -->
    <header class="dashboard-nav">
        <div class="nav-brand">
            <span class="brand-mark" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M17.5 19H9a7 7 0 1 1 6.71-9h1.79a4.5 4.5 0 1 1 0 9Z"/><path d="m9.5 14 2 2 3.5-3.5"/></svg></span>
            <div>
                <span class="nav-brand-name">Multi-Cloud Backup Utility</span>
                <span class="nav-brand-tag">Enterprise Backup &amp; Disaster Recovery</span>
            </div>
        </div>
        <div class="nav-actions">
            <div class="live-indicator">
                <span class="pulsing-dot"></span> Auto-sync active
            </div>
            <span class="user-chip">
                <span class="avatar"><%= (currentUser.fullName() != null && !currentUser.fullName().isBlank()) ? currentUser.fullName().trim().substring(0, 1).toUpperCase() : "U" %></span>
                <span class="user-name">Signed in as <b><%= currentUser.fullName() %></b></span>
            </span>
            <a href="<%= request.getContextPath() %>/logout" class="action-btn action-btn-danger"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><path d="m16 17 5-5-5-5"/><path d="M21 12H9"/></svg> Sign Out</a>
        </div>
    </header>

    <main class="dashboard-container">

        <div class="page-header">
            <h1 class="page-title">Dashboard</h1>
            <p class="page-subtitle">Monitor replication health and restore files from any provider.</p>
        </div>

        <% if (errorMsg != null) { %>
            <div class="alert alert-error"><%= errorMsg %></div>
        <% } %>
        <% if ("true".equals(uploaded)) { %>
            <div class="alert alert-success">File staged successfully. Cloud synchronization in progress.</div>
        <% } %>

        <!-- Metrics Overview -->
        <section class="stats-grid">
            <div class="card stat-card">
                <span class="stat-icon stat-icon-blue"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z"/><path d="M14 2v4a2 2 0 0 0 2 2h4"/></svg></span>
                <div>
                    <div class="stat-label">Total Backed-Up Files</div>
                    <div class="stat-value" id="stat-total"><%= (totalFiles != null) ? totalFiles : 0 %></div>
                </div>
            </div>
            <div class="card stat-card">
                <span class="stat-icon stat-icon-green"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z"/><path d="m9 12 2 2 4-4"/></svg></span>
                <div>
                    <div class="stat-label">Fully Replicated (Dual-Cloud)</div>
                    <div class="stat-value stat-value-green" id="stat-healthy"><%= (healthyCount != null) ? healthyCount : 0 %></div>
                </div>
            </div>
            <div class="card stat-card">
                <span class="stat-icon stat-icon-red"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><ellipse cx="12" cy="5" rx="9" ry="3"/><path d="M3 5v14a9 3 0 0 0 18 0V5"/><path d="M3 12a9 3 0 0 0 18 0"/></svg></span>
                <div>
                    <div class="stat-label">Backblaze B2 Copies</div>
                    <div class="stat-value" id="stat-b2"><%= (b2Healthy != null) ? b2Healthy : 0 %></div>
                </div>
            </div>
            <div class="card stat-card">
                <span class="stat-icon stat-icon-amber"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M8 3h8l6 10-4 7H6l-4-7Z"/><path d="m8 3 8 17"/><path d="M2 13h20"/></svg></span>
                <div>
                    <div class="stat-label">Google Drive Copies</div>
                    <div class="stat-value" id="stat-drive"><%= (driveHealthy != null) ? driveHealthy : 0 %></div>
                </div>
            </div>
        </section>

        <!-- Upload Form -->
        <section class="card upload-section">
            <span class="upload-icon"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 13v8"/><path d="M4 14.9A7 7 0 1 1 15.7 8h1.8a4.5 4.5 0 0 1 2.5 8.2"/><path d="m8 17 4-4 4 4"/></svg></span>
            <div class="upload-copy">
                <h3>Upload New Backup File</h3>
                <p>Files are staged locally, verified with MD5 checksums, and replicated to both Backblaze B2 and Google Drive.</p>
            </div>
            <form action="<%= request.getContextPath() %>/upload" method="post" enctype="multipart/form-data" class="upload-form">
                <input type="file" name="file" required class="form-input">
                <button type="submit" class="action-btn action-btn-primary">Start Multi-Cloud Backup</button>
            </form>
        </section>

        <!-- Files & Disaster Recovery Table -->
        <section class="card table-card">
            <div class="table-header">
                <h3>Tracked Files &amp; Provider Status</h3>
                <span class="table-meta">Last updated: <span id="last-refresh-time">just now</span></span>
            </div>
            <div class="table-scroll">
                <table>
                    <thead>
                        <tr>
                            <th>File Name</th>
                            <th>Size</th>
                            <th>MD5 Checksum</th>
                            <th>Backblaze B2</th>
                            <th>Google Drive</th>
                            <th>Recovery Audit</th>
                            <th>Actions</th>
                        </tr>
                    </thead>
                    <tbody id="files-tbody">
                        <% if (files == null || files.isEmpty()) { %>
                            <tr id="empty-row">
                                <td colspan="7" class="empty-state">
                                    No backup files found. Upload a file above or place files in your watched folder to begin.
                                </td>
                            </tr>
                        <% } else {
                            for (BackupFile f : files) {
                                List<SyncJob> jobs = (jobsByFileId != null) ? jobsByFileId.get(f.fileId()) : null;
                                SyncJob b2Job = null;
                                SyncJob driveJob = null;
                                if (jobs != null) {
                                    for (SyncJob j : jobs) {
                                        if ("B2".equalsIgnoreCase(j.provider())) b2Job = j;
                                        if ("GOOGLE_DRIVE".equalsIgnoreCase(j.provider())) driveJob = j;
                                    }
                                }
                                List<RestoreLog> logs = (logsByFileId != null) ? logsByFileId.get(f.fileId()) : null;
                        %>
                            <tr id="file-row-<%= f.fileId() %>">
                                <td>
                                    <div class="file-cell">
                                        <span class="file-icon"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z"/><path d="M14 2v4a2 2 0 0 0 2 2h4"/></svg></span>
                                        <div>
                                            <div class="file-name"><%= f.originalName() %></div>
                                            <div class="file-date"><%= f.createdAt() %></div>
                                        </div>
                                    </div>
                                </td>
                                <td><%= String.format("%.2f KB", f.sizeBytes() / 1024.0) %></td>
                                <td><code class="hash-pill"><%= f.md5Hex().substring(0, Math.min(12, f.md5Hex().length())) %>...</code></td>
                                <td>
                                    <% if (b2Job != null) { %>
                                        <span class="badge badge-<%= b2Job.status().name().toLowerCase() %>">
                                            <span class="badge-dot"></span> <%= b2Job.status().name() %>
                                        </span>
                                        <% if (b2Job.status() == SyncJob.SyncStatus.FAILED) { %>
                                            <button data-job-id="<%= b2Job.jobId() %>" onclick="retryJob(this.dataset.jobId)" class="action-btn action-btn-sm">Retry</button>
                                        <% } %>
                                    <% } else { %>
                                        <span class="badge badge-pending"><span class="badge-dot"></span> PENDING</span>
                                    <% } %>
                                </td>
                                <td>
                                    <% if (driveJob != null) { %>
                                        <span class="badge badge-<%= driveJob.status().name().toLowerCase() %>">
                                            <span class="badge-dot"></span> <%= driveJob.status().name() %>
                                        </span>
                                        <% if (driveJob.status() == SyncJob.SyncStatus.FAILED) { %>
                                            <button data-job-id="<%= driveJob.jobId() %>" onclick="retryJob(this.dataset.jobId)" class="action-btn action-btn-sm">Retry</button>
                                        <% } %>
                                    <% } else { %>
                                        <span class="badge badge-pending"><span class="badge-dot"></span> PENDING</span>
                                    <% } %>
                                </td>
                                <td>
                                    <% if (logs != null && !logs.isEmpty()) {
                                        RestoreLog lastLog = logs.get(0);
                                    %>
                                        <span class="audit">
                                            Outcome: <b><%= lastLog.outcome() %></b><br>
                                            Provider: <%= lastLog.provider() %>
                                            <%= lastLog.usedFallback() ? "<span class='audit-fallback'>(Fallback)</span>" : "" %>
                                        </span>
                                    <% } else { %>
                                        <span class="muted-sm">No restore requested</span>
                                    <% } %>
                                </td>
                                <td>
                                    <a href="<%= request.getContextPath() %>/restore?fileId=<%= f.fileId() %>" class="action-btn action-btn-primary"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><path d="m7 10 5 5 5-5"/><path d="M12 15V3"/></svg> Restore File
                                    </a>
                                </td>
                            </tr>
                        <%  }
                        } %>
                    </tbody>
                </table>
            </div>
        </section>

    </main>

    <!-- Client-side Polling Script (Section 11.4: 5s interval) -->
    <script>
        function retryJob(jobId) {
            fetch('<%= request.getContextPath() %>/api/retry?jobId=' + jobId, { method: 'POST' })
                .then(res => res.json())
                .then(data => {
                    if (data.success) {
                        fetchStatus();
                    } else {
                        alert('Retry failed: ' + (data.error || 'Unknown error'));
                    }
                })
                .catch(err => console.error('Error triggering retry:', err));
        }

        function fetchStatus() {
            fetch('<%= request.getContextPath() %>/api/status')
                .then(res => {
                    if (!res.ok) throw new Error('Status API HTTP ' + res.status);
                    return res.json();
                })
                .then(data => {
                    document.getElementById('stat-total').textContent = data.totalFiles || 0;
                    document.getElementById('stat-healthy').textContent = data.healthyFiles || 0;
                    document.getElementById('stat-b2').textContent = data.b2SuccessCount || 0;
                    document.getElementById('stat-drive').textContent = data.driveSuccessCount || 0;
                    document.getElementById('last-refresh-time').textContent = new Date().toLocaleTimeString();

                    if (data.files && data.files.length > 0) {
                        const tbody = document.getElementById('files-tbody');
                        let html = '';
                        data.files.forEach(f => {
                            let b2Job = f.jobs.find(j => j.provider === 'B2');
                            let driveJob = f.jobs.find(j => j.provider === 'GOOGLE_DRIVE');

                            function renderBadge(job) {
                                if (!job) return '<span class="badge badge-pending"><span class="badge-dot"></span> PENDING</span>';
                                let statusLower = job.status.toLowerCase();
                                let btn = job.status === 'FAILED' ? ` <button onclick="retryJob(\${job.jobId})" class="action-btn action-btn-sm">Retry</button>` : '';
                                return `<span class="badge badge-\${statusLower}"><span class="badge-dot"></span> \${job.status}</span>\${btn}`;
                            }

                            html += `
                                <tr id="file-row-\${f.fileId}">
                                    <td>
                                    <div class="file-cell">
                                        <span class="file-icon"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z"/><path d="M14 2v4a2 2 0 0 0 2 2h4"/></svg></span>
                                        <div>
                                            <div class="file-name">\${escapeHtml(f.originalName)}</div>
                                            <div class="file-date">\${f.createdAt || ''}</div>
                                        </div>
                                    </div>
                                </td>
                                    <td>\${(f.sizeBytes / 1024).toFixed(2)} KB</td>
                                    <td><code class="hash-pill">\${f.md5Hex ? f.md5Hex.substring(0, 12) + '...' : ''}</code></td>
                                    <td>\${renderBadge(b2Job)}</td>
                                    <td>\${renderBadge(driveJob)}</td>
                                    <td><span class="muted-sm">Active</span></td>
                                    <td>
                                        <a href="<%= request.getContextPath() %>/restore?fileId=\${f.fileId}" class="action-btn action-btn-primary"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><path d="m7 10 5 5 5-5"/><path d="M12 15V3"/></svg> Restore File
                                        </a>
                                    </td>
                                </tr>
                            `;
                        });
                        tbody.innerHTML = html;
                    }
                })
                .catch(err => console.debug('Status poll error:', err));
        }

        function escapeHtml(text) {
            if (!text) return '';
            return text.replace(/[&<>"']/g, function(m) {
                return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#039;' }[m];
            });
        }

        // Poll every 5 seconds
        setInterval(fetchStatus, 5000);
    </script>
</body>
</html>

