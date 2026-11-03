@echo off
REM ============================================================
REM Google Drive OAuth Re-authorization Utility
REM Multi-Cloud Backup & Disaster Recovery Tool
REM ============================================================
cd /d "%~dp0"

echo ============================================================
echo   Google Drive OAuth Re-authorization Utility
echo ============================================================
echo.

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

if not exist "client_secret.json" (
    echo ERROR: client_secret.json not found in the project root!
    echo Please make sure your Google Cloud OAuth client secret file is placed here.
    pause
    exit /b 1
)

echo [1/2] Clearing previous stored tokens...
if exist "tokens\StoredCredential" (
    del /f /q "tokens\StoredCredential"
    echo Previous tokens\StoredCredential removed.
)

echo.
echo [2/2] Launching Google Drive authorization...
echo A browser window will open shortly at http://localhost:8888/
echo 1. Sign in with your Google account.
echo 2. If you see 'Google hasn't verified this app', click 'Advanced' -^> 'Go to MultiCloud-Backup-Tool (unsafe)'.
echo 3. Grant the permission to create/manage Google Drive files for this app.
echo 4. After approval, the tokens will be saved automatically.
echo.

call "%MVN%" compile exec:java

echo.
pause

