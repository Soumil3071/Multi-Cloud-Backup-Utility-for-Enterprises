<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Create Account - Multi-Cloud Backup Utility</title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/css/style.css?v=3">
</head>
<body>
<div class="auth-container">
    <div class="auth-card">
        <div class="brand-header">
            <span class="brand-mark brand-mark-lg" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M17.5 19H9a7 7 0 1 1 6.71-9h1.79a4.5 4.5 0 1 1 0 9Z"/><path d="m9.5 14 2 2 3.5-3.5"/></svg></span>
            <h1 class="brand-title">Multi-Cloud Backup Utility</h1>
            <p class="brand-subtitle">Create an account to start protecting your files</p>
        </div>

        <% if (request.getAttribute("errorMessage") != null) { %>
            <div class="alert alert-error">
                <%= request.getAttribute("errorMessage") %>
            </div>
        <% } %>

        <form action="${pageContext.request.contextPath}/register" method="post">
            <div class="form-group">
                <label for="fullName" class="form-label">Full name</label>
                <input type="text" id="fullName" name="fullName" class="form-input" 
                       value="<%= request.getAttribute("fullName") != null ? request.getAttribute("fullName") : "" %>" 
                       required autofocus>
            </div>

            <div class="form-group">
                <label for="email" class="form-label">Email address</label>
                <input type="email" id="email" name="email" class="form-input" 
                       value="<%= request.getAttribute("email") != null ? request.getAttribute("email") : "" %>" 
                       required autocomplete="email">
            </div>

            <div class="form-group">
                <label for="password" class="form-label">Password</label>
                <input type="password" id="password" name="password" class="form-input" 
                       required minlength="6" autocomplete="new-password">
            </div>

            <div class="form-group">
                <label for="confirmPassword" class="form-label">Confirm password</label>
                <input type="password" id="confirmPassword" name="confirmPassword" class="form-input" 
                       required minlength="6" autocomplete="new-password">
            </div>

            <button type="submit" class="btn btn-primary">Create account</button>
        </form>

        <div class="auth-footer">
            Already have an account? <a href="${pageContext.request.contextPath}/login">Sign in</a>
        </div>
    </div>
    <p class="auth-tagline">MD5-verified replication across Backblaze B2 &amp; Google Drive</p>
</div>
</body>
</html>

