<%@ page contentType="text/html;charset=UTF-8" language="java" isErrorPage="true" %>
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Application Error - Multi-Cloud Backup Utility</title>
    <link rel="stylesheet" href="<%= request.getContextPath() %>/css/style.css?v=3">
    <style>
        .error-card {
            background: var(--bg-surface);
            border: 1px solid var(--border-color);
            border-radius: var(--radius-card);
            box-shadow: var(--shadow-soft);
            max-width: 540px;
            width: 100%;
            padding: 32px;
            text-align: center;
        }
        .error-code {
            font-size: 48px;
            font-weight: 700;
            color: #DC2626;
            margin-bottom: 8px;
        }
        .error-message {
            font-size: 16px;
            color: var(--text-primary);
            margin-bottom: 24px;
        }
        .error-details {
            background: var(--bg-muted);
            border: 1px solid var(--border-color);
            border-radius: var(--radius-card);
            padding: 12px;
            font-family: monospace;
            font-size: 12px;
            color: var(--text-secondary);
            text-align: left;
            margin-bottom: 24px;
            max-height: 140px;
            overflow-y: auto;
            word-break: break-all;
        }
    </style>
</head>
<body>
    <div class="auth-container">
        <div class="error-card">
            <div class="error-code-big error-code-danger">
                <%= (response.getStatus() != 0) ? response.getStatus() : 500 %>
            </div>
            <h2 style="font-size: 20px; font-weight: 600; margin-bottom: 8px;">An unexpected error occurred</h2>
            <p class="error-message">
                The multi-cloud system encountered an issue processing your request. All background cloud backups and data integrity remain secure.
            </p>

            <% if (exception != null && exception.getMessage() != null) { %>
                <div class="error-details">
                    <b>Exception:</b> <%= exception.getClass().getSimpleName() %><br>
                    <b>Message:</b> <%= exception.getMessage() %>
                </div>
            <% } %>

            <div style="display: flex; gap: 12px; justify-content: center;">
                <a href="<%= request.getContextPath() %>/dashboard" class="btn btn-primary" style="width: auto; padding: 8px 20px;">
                    Return to Dashboard
                </a>
                <a href="<%= request.getContextPath() %>/login" class="action-btn" style="padding: 8px 20px;">
                    Sign In
                </a>
            </div>
        </div>
    </div>
</body>
</html>

