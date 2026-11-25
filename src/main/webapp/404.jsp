<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Page Not Found - CloudVault</title>
    <link rel="stylesheet" href="<%= request.getContextPath() %>/css/style.css?v=2">
</head>
<body>
    <div class="auth-container">
        <div class="auth-card" style="text-align: center; max-width: 480px;">
            <div style="font-size: 54px; font-weight: 700; color: var(--accent); margin-bottom: 8px;">404</div>
            <h2 style="font-size: 20px; font-weight: 600; margin-bottom: 8px;">Page Not Found</h2>
            <p style="color: var(--text-secondary); margin-bottom: 24px; font-size: 14px;">
                The resource or file you requested does not exist or has been moved.
            </p>
            <a href="<%= request.getContextPath() %>/dashboard" class="btn btn-primary">
                Return to Dashboard
            </a>
        </div>
    </div>
</body>
</html>

