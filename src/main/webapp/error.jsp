<%@ page contentType="text/html;charset=UTF-8" language="java" isErrorPage="true" %>
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Application error | CloudVault</title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/css/style.css?v=4">
</head>
<body>
<main class="auth-container">
    <div class="auth-card">
        <header class="app-header">
            <%@ include file="/WEB-INF/cloudvault-brand.jspf" %>
        </header>
        <div class="auth-content">
            <div class="error-code"><%= response.getStatus() %></div>
            <h1>An unexpected error occurred</h1>
            <p class="auth-intro">CloudVault couldn't complete your request.</p>
            <div class="error-actions">
                <a href="${pageContext.request.contextPath}/dashboard" class="btn btn-primary">Return to dashboard</a>
                <a href="${pageContext.request.contextPath}/login" class="btn btn-secondary">Sign in</a>
            </div>
        </div>
    </div>
</main>
</body>
</html>
