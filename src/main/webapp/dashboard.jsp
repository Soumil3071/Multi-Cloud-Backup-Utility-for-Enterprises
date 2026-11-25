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
    <title>Dashboard - Multi-Cloud Backup & Recovery</title>
    <link rel="stylesheet" href="<%= request.getContextPath() %>/css/style.css?v=2">
    <style>
        .dashboard-nav {
            background: var(--bg-surface);
            border-bottom: 1px solid var(--border-color);
            padding: 14px 28px;
            display: flex;
            justify-content: space-between;
            align-items: center;
        }
        .dashboard-container {
            max-width: 1200px;
            margin: 32px auto;
            padding: 0 20px;
        }
        .stats-grid {
            display: grid;
            grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
            gap: 16px;
            margin-bottom: 28px;
        }
        .stat-card {
            background: var(--bg-surface);
            border: 1px solid var(--border-color);
            border-radius: var(--radius-card);
            padding: 20px;
            box-shadow: var(--shadow-soft);
        }
        .stat-label {
            font-size: 13px;
            color: var(--text-secondary);
            font-weight: 500;
            margin-bottom: 6px;
        }
        .stat-value {
            font-size: 26px;
            font-weight: 700;
            color: var(--text-primary);
        }
        .upload-section {
            background: var(--bg-surface);
            border: 1px dashed var(--border-color);
            border-radius: var(--radius-card);
            padding: 24px;
            margin-bottom: 28px;
            text-align: center;
        }
        .table-card {
            background: var(--bg-surface);
            border: 1px solid var(--border-color);
            border-radius: var(--radius-card);
            box-shadow: var(--shadow-soft);
            overflow: hidden;
        }
        .table-header {
            padding: 16px 20px;
            border-bottom: 1px solid var(--border-color);
            display: flex;
            justify-content: space-between;
            align-items: center;
        }
        table {
            width: 100%;
            border-collapse: collapse;
            text-align: left;
            font-size: 13px;
        }
        th {
            background: var(--bg-muted);
            padding: 12px 18px;
            font-weight: 600;
            color: var(--text-secondary);
            border-bottom: 1px solid var(--border-color);
        }
        td {
            padding: 14px 18px;
            border-bottom: 1px solid var(--border-color);
            vertical-align: middle;
        }
        tr:last-child td {
            border-bottom: none;
        }
        .badge {
            display: inline-flex;
            align-items: center;
            padding: 3px 8px;
            border-radius: 12px;
            font-size: 11px;
            font-weight: 600;
            margin-right: 4px;
        }
        .badge-dot {
            width: 6px;
            height: 6px;
            border-radius: 50%;
            margin-right: 5px;
        }
        .badge-success { background: var(--badge-success-bg); color: var(--badge-success-text); }
        .badge-success .badge-dot { background: var(--badge-success-dot); }
        .badge-pending { background: var(--badge-pending-bg); color: var(--badge-pending-text); }
        .badge-pending .badge-dot { background: var(--badge-pending-dot); }
        .badge-failed { background: var(--badge-failed-bg); color: var(--badge-failed-text); }
        .badge-failed .badge-dot { background: var(--badge-failed-dot); }
        .action-btn {
            padding: 6px 12px;
            font-size: 12px;
            font-weight: 500;
            border-radius: var(--radius-btn);
            cursor: pointer;
            text-decoration: none;
            display: inline-block;
            border: 1px solid var(--border-color);
            background: var(--bg-surface);
            color: var(--text-primary);
            transition: all 0.15s ease;
        }
        .action-btn:hover {
            background: var(--bg-muted);
        }
        .action-btn-primary {
            background: var(--accent);
            color: #FFFFFF;
            border-color: var(--accent);
        }
        .action-btn-primary:hover {
            background: var(--accent-hover);
        }
        .live-indicator {
            display: inline-flex;
            align-items: center;
            font-size: 12px;
            color: var(--text-secondary);
        }
        .pulsing-dot {
            width: 8px;
            height: 8px;
            background: #10B981;
            border-radius: 50%;
            margin-right: 6px;
            animation: pulse 2s infinite;
        }
        @keyframes pulse {
            0% { transform: scale(0.95); box-shadow: 0 0 0 0 rgba(16, 185, 129, 0.7); }
            70% { transform: scale(1); box-shadow: 0 0 0 6px rgba(16, 185, 129, 0); }
            100% { transform: scale(0.95); box-shadow: 0 0 0 0 rgba(16, 185, 129, 0); }
        }
    </style>
</head>
<body>

    <!-- Navigation Header -->
    <header class="dashboard-nav">
        <div>
            <span style="font-weight: 700; font-size: 16px; color: #EF4444;">CloudVault</span>
            <span style="color: var(--text-secondary); margin-left: 8px; font-size: 13px;">Enterprise Backup & DR</span>
        </div>
        <div style="display: flex; align-items: center; gap: 16px;">
            <div class="live-indicator">
                <span class="pulsing-dot"></span> Auto-sync active (5s poll)
            </div>
            <span style="font-size: 13px; color: var(--text-secondary);">Logged in as <b><%= currentUser.fullName() %></b></span>
            <a href="<%= request.getContextPath() %>/logout" class="action-btn" style="color: #DC2626;">Sign Out</a>
        </div>
    </header>

    <main class="dashboard-container">

        <% if (errorMsg != null) { %>
            <div class="alert alert-error"><%= errorMsg %></div>
        <% } %>
        <% if ("true".equals(uploaded)) { %>
            <div class="alert alert-success">File staged successfully. Cloud synchronization in progress.</div>
        <% } %>

        <!-- Metrics Overview (Section 11) -->
        <section class="stats-grid">
            <div class="stat-card">
                <div class="stat-label">Total Backed-Up Files</div>
                <div class="stat-value" id="stat-total"><%= (totalFiles != null) ? totalFiles : 0 %></div>
            </div>
            <div class="stat-card">
                <div class="stat-label">Fully Replicated (Dual-Cloud)</div>
                <div class="stat-value" style="color: #16A34A;" id="stat-healthy"><%= (healthyCount != null) ? healthyCount : 0 %></div>
            </div>
            <div class="stat-card">
                <div class="stat-label">Backblaze B2 Nodes Active</div>
                <div class="stat-value" id="stat-b2"><%= (b2Healthy != null) ? b2Healthy : 0 %></div>
            </div>
            <div class="stat-card">
                <div class="stat-label">Google Drive Nodes Active</div>
                <div class="stat-value" id="stat-drive"><%= (driveHealthy != null) ? driveHealthy : 0 %></div>
            </div>
        </section>

        <!-- Upload Form -->
        <section class="upload-section">
            <h3 style="margin-bottom: 8px; font-weight: 600;">Upload New Backup File</h3>
            <p style="color: var(--text-secondary); font-size: 13px; margin-bottom: 16px;">
                Files are staged locally, verified with MD5 checksums, and asynchronously replicated to both Backblaze B2 and Google Drive.
            </p>
            <form action="<%= request.getContextPath() %>/upload" method="post" enctype="multipart/form-data" style="display: flex; justify-content: center; align-items: center; gap: 12px; flex-wrap: wrap;">
                <input type="file" name="file" required class="form-input" style="max-width: 320px;">
                <button type="submit" class="action-btn action-btn-primary" style="padding: 9px 18px;">Start Multi-Cloud Backup</button>
            </form>
        </section>

        <!-- Files & Disaster Recovery Table -->
        <section class="table-card">
            <div class="table-header">
                <h3 style="font-size: 15px; font-weight: 600;">Tracked Files & Provider Status</h3>
                <span style="font-size: 12px; color: var(--text-secondary);">Last updated: <span id="last-refresh-time">just now</span></span>
            </div>
            <div style="overflow-x: auto;">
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
                                <td colspan="7" style="text-align: center; color: var(--text-secondary); padding: 32px;">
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
                                    <b><%= f.originalName() %></b>
                                    <div style="font-size: 11px; color: var(--text-secondary);"><%= f.createdAt() %></div>
                                </td>
                                <td><%= String.format("%.2f KB", f.sizeBytes() / 1024.0) %></td>
                                <td><code style="font-size: 11px; background: var(--bg-muted); padding: 2px 4px; border-radius: 4px;"><%= f.md5Hex().substring(0, Math.min(12, f.md5Hex().length())) %>...</code></td>
                                <td>
                                    <% if (b2Job != null) { %>
                                        <span class="badge badge-<%= b2Job.status().name().toLowerCase() %>">
                                            <span class="badge-dot"></span> <%= b2Job.status().name() %>
                                        </span>
                                        <% if (b2Job.status() == SyncJob.SyncStatus.FAILED) { %>
                                            <button data-job-id="<%= b2Job.jobId() %>" onclick="retryJob(this.dataset.jobId)" class="action-btn" style="font-size: 10px; padding: 2px 6px;">Retry</button>
                                        <% } %>
                                    <% } else { %>
                                        <span class="badge badge-pending">PENDING</span>
                                    <% } %>
                                </td>
                                <td>
                                    <% if (driveJob != null) { %>
                                        <span class="badge badge-<%= driveJob.status().name().toLowerCase() %>">
                                            <span class="badge-dot"></span> <%= driveJob.status().name() %>
                                        </span>
                                        <% if (driveJob.status() == SyncJob.SyncStatus.FAILED) { %>
                                            <button data-job-id="<%= driveJob.jobId() %>" onclick="retryJob(this.dataset.jobId)" class="action-btn" style="font-size: 10px; padding: 2px 6px;">Retry</button>
                                        <% } %>
                                    <% } else { %>
                                        <span class="badge badge-pending">PENDING</span>
                                    <% } %>
                                </td>
                                <td>
                                    <% if (logs != null && !logs.isEmpty()) {
                                        RestoreLog lastLog = logs.get(0);
                                    %>
                                        <span style="font-size: 11px;">
                                            Outcome: <b><%= lastLog.outcome() %></b><br>
                                            Provider: <%= lastLog.provider() %>
                                            <%= lastLog.usedFallback() ? "<span style='color:#D97706;'>(Fallback)</span>" : "" %>
                                        </span>
                                    <% } else { %>
                                        <span style="color: var(--text-secondary); font-size: 11px;">No restore requested</span>
                                    <% } %>
                                </td>
                                <td>
                                    <a href="<%= request.getContextPath() %>/restore?fileId=<%= f.fileId() %>" class="action-btn action-btn-primary" style="font-size: 12px; padding: 5px 10px;">
                                        Restore File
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
                                let btn = job.status === 'FAILED' ? ` <button onclick="retryJob(\${job.jobId})" class="action-btn" style="font-size: 10px; padding: 2px 6px;">Retry</button>` : '';
                                return `<span class="badge badge-\${statusLower}"><span class="badge-dot"></span> \${job.status}</span>\${btn}`;
                            }

                            html += `
                                <tr id="file-row-\${f.fileId}">
                                    <td>
                                        <b>\${escapeHtml(f.originalName)}</b>
                                        <div style="font-size: 11px; color: var(--text-secondary);">\${f.createdAt || ''}</div>
                                    </td>
                                    <td>\${(f.sizeBytes / 1024).toFixed(2)} KB</td>
                                    <td><code style="font-size: 11px; background: var(--bg-muted); padding: 2px 4px; border-radius: 4px;">\${f.md5Hex ? f.md5Hex.substring(0, 12) + '...' : ''}</code></td>
                                    <td>\${renderBadge(b2Job)}</td>
                                    <td>\${renderBadge(driveJob)}</td>
                                    <td><span style="color: var(--text-secondary); font-size: 11px;">Active</span></td>
                                    <td>
                                        <a href="<%= request.getContextPath() %>/restore?fileId=\${f.fileId}" class="action-btn action-btn-primary" style="font-size: 12px; padding: 5px 10px;">
                                            Restore File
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

