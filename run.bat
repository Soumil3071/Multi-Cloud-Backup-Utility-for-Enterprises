@echo off
REM ============================================================
REM Multi-Cloud Backup & Disaster Recovery Tool: Run Script
REM Prerequisites: Docker Desktop (running), JDK, Maven (on PATH or MAVEN_HOME set)
REM ============================================================
cd /d "%~dp0"

echo [0/3] Checking prerequisites...

where docker >nul 2>&1
if errorlevel 1 (
    echo ERROR: Docker not found. Install and start Docker Desktop.
    pause
    exit /b 1
)
docker info >nul 2>&1
if errorlevel 1 (
    echo ERROR: Docker is installed but not running. Start Docker Desktop and retry.
    pause
    exit /b 1
)

where java >nul 2>&1
if errorlevel 1 (
    echo ERROR: Java not found. Install a JDK and make sure it is on PATH.
    pause
    exit /b 1
)

set "MVN="
where mvn.cmd >nul 2>&1
if not errorlevel 1 set "MVN=mvn.cmd"
if not defined MVN if defined MAVEN_HOME if exist "%MAVEN_HOME%\bin\mvn.cmd" set "MVN=%MAVEN_HOME%\bin\mvn.cmd"
if not defined MVN if exist "D:\apache-maven-3.9.6\bin\mvn.cmd" set "MVN=D:\apache-maven-3.9.6\bin\mvn.cmd"
if not defined MVN (
    where mvn >nul 2>&1
    if not errorlevel 1 set "MVN=mvn.cmd"
)
if not defined MVN (
    echo ERROR: Maven not found. Install Maven and add it to PATH, or set MAVEN_HOME.
    pause
    exit /b 1
)

if not exist "src\main\resources\config.properties" (
    copy "src\main\resources\config.properties.example" "src\main\resources\config.properties" >nul
    echo.
    echo Created src\main\resources\config.properties from the example.
    echo Edit it and fill in DB_PASSWORD, B2_KEY_ID, B2_APP_KEY, B2_BUCKET and the Google Drive
    echo settings ^(client_secret.json, DRIVE_FOLDER_ID^), then run this script again.
    echo Note: DB_PASSWORD must be "root" to match the MySQL container created below.
    pause
    exit /b 1
)

echo.
echo [1/3] Verifying MySQL 8 Container...
docker inspect mysql-backup >nul 2>&1
if errorlevel 1 (
    echo Creating and starting mysql-backup container...
    docker run -d --name mysql-backup -p 3306:3306 -e MYSQL_ROOT_PASSWORD=root -e MYSQL_DATABASE=multicloud_backup mysql:8.0
) else (
    docker ps | findstr "mysql-backup" >nul
    if errorlevel 1 (
        echo Starting existing mysql-backup container...
        docker start mysql-backup
    ) else (
        echo MySQL container is already running.
    )
)

echo.
echo [2/3] Building WAR package...
call "%MVN%" clean package -DskipTests
if errorlevel 1 (
    echo Build failed.
    pause
    exit /b 1
)

echo.
echo [3/3] Starting Tomcat Server on http://localhost:8080/ ...
call "%MVN%" cargo:run

pause
