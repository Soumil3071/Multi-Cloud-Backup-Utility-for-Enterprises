<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Page not found | CloudVault</title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/css/style.css?v=4">
</head>
<body>
<main class="auth-container">
    <div class="auth-card">
        <header class="app-header">
            <%@ include file="/WEB-INF/cloudvault-brand.jspf" %>
        </header>
        <div class="auth-content">
            <div class="error-code">404</div>
            <h1>Page not found</h1>
            <p class="auth-intro">The page or file you requested may have moved.</p>
            <a href="${pageContext.request.contextPath}/dashboard" class="btn btn-primary">Return to dashboard</a>
        </div>
    </div>
</main>
</body>
</html>
