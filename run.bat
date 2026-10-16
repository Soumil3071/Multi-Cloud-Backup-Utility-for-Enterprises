@echo off
REM ============================================================
REM Multi-Cloud Backup & Disaster Recovery Tool: Run Script
REM ============================================================

echo [1/3] Verifying MySQL 8 Container...
docker inspect mysql-backup >nul 2>&1
if %ERRORLEVEL% NEQ 0 (
    echo Creating and starting mysql-backup container...
    docker run -d --name mysql-backup -p 3306:3306 -e MYSQL_ROOT_PASSWORD=root -e MYSQL_DATABASE=multicloud_backup mysql:8.0
) else (
    docker ps | findstr "mysql-backup" >nul
    if %ERRORLEVEL% NEQ 0 (
        echo Starting existing mysql-backup container...
        docker start mysql-backup
    ) else (
        echo MySQL container is already running.
    )
)

echo.
echo [2/3] Building WAR package...
call "D:\apache-maven-3.9.6\bin\mvn.cmd" clean package -DskipTests

echo.
echo [3/3] Starting Tomcat Server on http://localhost:8080/ ...
call "D:\apache-maven-3.9.6\bin\mvn.cmd" cargo:run

pause

