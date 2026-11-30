# How to Run the Project: 3 Launch Methods

This guide provides three flexible ways to launch the **Multi-Cloud Backup & Disaster Recovery Tool** on any machine (your own or a teammate's computer).

---

## Prerequisites Checklist

Before running, make sure the following are installed and running:

1. **Docker Desktop**: Installed and running (required for the MySQL 8 container in all methods).
2. **Java 17+**: Required for Option 1 and Option 3 (`java -version`).
3. **Apache Maven 3.8+**: Required for Option 1 and Option 3 (`mvn -version`).
4. **Configuration & Credentials**:
   - Ensure `client_secret.json` and the `tokens/` folder are present in the project root directory.
   - Ensure `src/main/resources/config.properties` has the Backblaze B2 credentials configured.

> [!NOTE]
> **Automatic Schema Migration**: You do **not** need to manually import any SQL tables or schemas! The application uses HikariCP and automatically runs idempotent schema initialization on startup (`DbConnectionManager.initSchema()`).

---

## Method 1: The 1-Click Batch Script (Recommended for Windows)

The easiest and quickest method. It automatically verifies/provisions the MySQL Docker container, compiles the WAR package, and starts an embedded Tomcat 10 server.

### Steps:

1. Open PowerShell or Command Prompt in the project root (`D:\Cloud Computing`).
2. Run:

   ```cmd
   .\run.bat
   ```

   *(Or simply double-click `run.bat` in Windows File Explorer).*

### What happens behind the scenes:

- Verifies if the `mysql-backup` Docker container exists. If missing, it creates and starts `mysql:8.0` on port `3306` (`root:root`, database `multicloud_backup`).
- Builds the production WAR package via Maven.
- Downloads and launches Apache Tomcat 10 automatically via the Cargo plugin.

### Access URL:

👉 **[http://localhost:8080/](http://localhost:8080/)**

To stop the server: Press `Ctrl + C` in the terminal.

---

## Method 2: Pure Docker Compose (Full Containerization)

Use this method if your teammate does not have Maven or Java installed on their machine and wants to run both the **MySQL Database** and the **Tomcat Web Server** inside Docker containers.

### Steps:

1. Open terminal in the project root.
2. (Optional, if WAR is not pre-packaged) Build the WAR or use the existing `target/multicloud-backup.war`:
   ```bash
   mvn clean package -DskipTests
   ```
3. Start both services in detached mode:
   ```bash
   docker compose up -d
   ```
4. Check that both containers are running:
   ```bash
   docker compose ps
   ```

### Access URL:

👉 **[http://localhost:8080/](http://localhost:8080/)**

### To Stop:

```bash
docker compose down
```

---

## Method 3: Step-by-Step Manual CLI

Use this method if you or your teammate prefer running each component explicitly in separate terminal commands for full debugging control.

### Step 1: Start the MySQL 8 Docker Container

Run the following command to spin up the database container:

```bash
docker run -d --name mysql-backup -p 3306:3306 -e MYSQL_ROOT_PASSWORD=root -e MYSQL_DATABASE=multicloud_backup mysql:8.0
```

*(If the container already exists from a previous run, simply execute `docker start mysql-backup`).*

### Step 2: Package the Application WAR

Build the WAR archive without re-running unit tests:

```bash
mvn clean package -DskipTests
```

### Step 3: Launch Tomcat 10 via Cargo

Start the Tomcat container:

```bash
mvn cargo:run
```

Wait until you see:

```text
[INFO] [talledLocalContainer] Tomcat 10.x Started on port [8080]
```

### Access URL:

👉 **[http://localhost:8080/](http://localhost:8080/)**

To stop the server: Press `Ctrl + C` in the terminal.

---

## Google Drive Authorization & Re-authorization

Google OAuth refresh tokens in "Testing" mode expire every **7 days** or if revoked (causing `invalid_grant: Token has been expired or revoked`).

To authorize for the first time or re-authorize after token expiration:

### Quick Method:

Run the provided helper script:

```cmd
.\reauthorize-drive.bat
```

*(or double click `reauthorize-drive.bat` in File Explorer)*

click this for reauthor: http://localhost:8080/

### Manual Method:

1. Delete the old credential file: `del tokens\StoredCredential`
2. Run the authorizer:
   ```bash
   mvn compile exec:java
   ```
3. A browser window will open automatically at `http://localhost:8888/`.
4. Sign in with your Google account, click **Advanced** -> **Go to MultiCloud-Backup-Tool (unsafe)**, grant the permission, and submit.
5. The fresh token will be automatically saved into `tokens/StoredCredential`.

> [!TIP]
> **How to make Google Drive tokens permanent (never expire after 7 days)**:
> In the [Google Cloud Console](https://console.cloud.google.com/apis/credentials/consent):
> Navigate to **APIs & Services** -> **OAuth consent screen** -> Click **"PUBLISH APP"** to change Publishing status from *Testing* to *In production*. This removes the 7-day token expiration limit.

---

## First-Time User Walkthrough

1. **Sign Up**: The application will automatically redirect any unauthenticated user to `/login`. Click *"Don't have an account? Register"* and create an account.
2. **Dashboard Overview**: Once logged in, you will see 4 summary metric cards and a file upload panel.
3. **Upload a Backup**: Select any test file (PDF, TXT, PNG, CSV under 20MB) and click **Start Multi-Cloud Backup**.
4. **Live Polling**: The file appears with status badges that automatically update every 5 seconds to green `SUCCESS` as Backblaze B2 and Google Drive replication completes.
5. **Disaster Recovery**: Click the **Restore File** button next to any file to test streaming download and MD5 integrity verification.

---

## Method 4: Deploy to Railway (Cloud Hosting)

The repo ships a multi-stage `Dockerfile` (Maven build → Tomcat 10.1/JDK 17), `docker-entrypoint.sh` and `railway.json`. No `config.properties`, `client_secret.json` or `tokens/` are baked into the image; everything comes from environment variables.

### 1. Create the project
- **Dashboard:** New Project → *Deploy from GitHub repo* → pick this repo. Railway detects `railway.json` and builds the Dockerfile.
- **CLI:** `railway login` → `railway init` → `railway up`.

### 2. Add MySQL
In the project, *+ Create → Database → MySQL*. Then on the app service, add these variable references (the entrypoint turns them into `DB_URL`/`DB_USER`/`DB_PASSWORD`):

```
MYSQLHOST=${{MySQL.MYSQLHOST}}
MYSQLPORT=${{MySQL.MYSQLPORT}}
MYSQLUSER=${{MySQL.MYSQLUSER}}
MYSQLPASSWORD=${{MySQL.MYSQLPASSWORD}}
MYSQLDATABASE=${{MySQL.MYSQLDATABASE}}
```
The app creates and upgrades its tables in the database selected by `MYSQLDATABASE` (or by `DB_URL` if set explicitly). The MySQL service provisions that database before the app starts.

### 3. Add app secrets (service → Variables)
```
B2_ENDPOINT, B2_REGION, B2_KEY_ID, B2_APP_KEY, B2_BUCKET, DRIVE_FOLDER_ID
GOOGLE_CLIENT_SECRET_B64      # base64 of client_secret.json
GOOGLE_STORED_CREDENTIAL_B64  # base64 of tokens/StoredCredential
```
Google's browser consent flow cannot run on a server, so authorize locally first (`reauthorize-drive.bat`), then encode the two files in PowerShell:
```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("client_secret.json"))
[Convert]::ToBase64String([IO.File]::ReadAllBytes("tokens\StoredCredential"))
```

### 4. Add a volume and a domain
- Service → *Settings → Volumes*: mount a volume at **`/data`**. Staged uploads and the refreshed Drive token live there and survive redeploys.
- Service → *Settings → Networking → Generate Domain*. Railway injects `$PORT`; the entrypoint binds Tomcat to it.

> [!NOTE]
> `LocalFolderWatcher` watches `/data/staging` on the server, not a folder on your PC, so in the cloud, backups are triggered through the web upload form.
