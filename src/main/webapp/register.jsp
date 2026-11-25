<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Create Account - Multi-Cloud Backup</title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/css/style.css?v=2">
</head>
<body>
<div class="auth-container">
    <div class="auth-card">
        <div class="brand-header">
            <h1 class="brand-title">Create Account</h1>
            <p class="brand-subtitle">Set up your multi-cloud backup workspace</p>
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
</div>
</body>
</html>

