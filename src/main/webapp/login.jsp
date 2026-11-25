<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Sign In - Multi-Cloud Backup</title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/css/style.css?v=2">
</head>
<body>
<div class="auth-container">
    <div class="auth-card">
        <div class="brand-header">
            <h1 class="brand-title">Multi-Cloud Backup</h1>
            <p class="brand-subtitle">Sign in to your disaster recovery dashboard</p>
        </div>

        <% if (request.getAttribute("errorMessage") != null) { %>
            <div class="alert alert-error">
                <%= request.getAttribute("errorMessage") %>
            </div>
        <% } %>

        <% if ("true".equals(request.getParameter("registered"))) { %>
            <div class="alert alert-success">
                Registration successful! Please sign in with your credentials.
            </div>
        <% } %>

        <% if ("true".equals(request.getParameter("logged_out"))) { %>
            <div class="alert alert-success">
                You have been logged out securely.
            </div>
        <% } %>

        <form action="${pageContext.request.contextPath}/login" method="post">
            <div class="form-group">
                <label for="email" class="form-label">Email address</label>
                <input type="email" id="email" name="email" class="form-input" required autocomplete="email" autofocus>
            </div>

            <div class="form-group">
                <label for="password" class="form-label">Password</label>
                <input type="password" id="password" name="password" class="form-input" required autocomplete="current-password">
            </div>

            <button type="submit" class="btn btn-primary">Sign in</button>
        </form>

        <div class="auth-footer">
            Don't have an account? <a href="${pageContext.request.contextPath}/register">Create one</a>
        </div>
    </div>
</div>
</body>
</html>

