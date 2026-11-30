# CloudVault

CloudVault is a Java web app for backing up files to Backblaze B2 and Google Drive. Its backup ledger shows the status of each copy, lets you retry failed transfers, and records which provider supplied a restored file.

## What it does

- Validates uploads, stages them on disk, and records an MD5 checksum for integrity checks.
- Queues a job for each cloud provider. Background workers track transfers independently, retry failures with backoff, and reset stalled jobs. The staging copy is cleared after both providers succeed.
- Restores from a valid staging copy when available, then tries Backblaze B2 and falls back to Google Drive if needed. The app checks restored files against the original checksum and records the result.
- Removes a backup and its stored copies from the ledger. If removal is incomplete, the ledger shows a pending state so you can retry it.

## Run locally

You’ll need JDK 17 or later, Maven, and Docker with Compose. To test replication, you’ll also need a Backblaze B2 bucket and a Google Cloud project with the Drive API enabled.

### 1. Configure storage

Copy [`config.properties.example`](src/main/resources/config.properties.example) to `src/main/resources/config.properties`.

```sh
cp src/main/resources/config.properties.example src/main/resources/config.properties
```

On Windows PowerShell, use `Copy-Item` in place of `cp`.

- **MySQL** — Keep the example database URL and user, and set `DB_PASSWORD=root` to match the local Compose configuration.
- **Backblaze B2** — Set `B2_ENDPOINT`, `B2_REGION`, `B2_BUCKET`, `B2_KEY_ID`, and `B2_APP_KEY` for your bucket and application key.
- **Google Drive** — Save the OAuth desktop client JSON as `client_secret.json` in the repository root. Set `DRIVE_FOLDER_ID` if you want to use a specific accessible folder.

Run the Drive authorization helper from the repository root and complete the browser consent flow. It saves the credential in `tokens/StoredCredential`.

```sh
mvn compile exec:java
```

Environment variables override values in `config.properties`. Keep the populated configuration file, OAuth client JSON, and stored credentials out of version control.

### 2. Build and start

```sh
mvn clean package -DskipTests
docker compose up -d
```

Compose mounts the built WAR at `target/multicloud-backup.war` into Tomcat. The app creates its MySQL tables on startup. Open [http://localhost:8080/](http://localhost:8080/) once it’s ready.

On Windows, you can run [`run.bat`](run.bat) after configuring storage to build the WAR and launch Tomcat via Maven Cargo. Use one launch method at a time. See the [running guide](HOW-TO-RUN.md) for manual startup, Drive reauthorization, and Railway deployment.

### 3. Try a backup

1. Select **Create account**, register, and sign in.
2. Select or drop a file in the backup ledger, then click **Stage file**. By default, the app accepts PDF, DOCX, PNG, JPG, TXT, ZIP, and CSV files up to 20 MB.
3. Wait for the ledger to show **Verified** for both providers. If a transfer fails, use **Retry** beside that provider.
4. Click **Restore** to download the file and check the recovery audit in the ledger.

Run `docker compose logs -f tomcat` to follow the application logs and `docker compose down` to stop the stack.

## Project layout

| Path | Purpose |
| --- | --- |
| [`src/main/webapp`](src/main/webapp) | JSP screens, CSS, and JavaScript for ledger updates |
| [`src/main/java/edu/cool/backup`](src/main/java/edu/cool/backup) | Jakarta Servlet controllers, background services, JDBC data access, and cloud adapters |
| [`src/main/resources/schema.sql`](src/main/resources/schema.sql) | MySQL schema for users, backup metadata, sync jobs, and the restore audit |
| [`src/test/java`](src/test/java) | JUnit 5 and Mockito tests |

The app runs on Tomcat 10.1 with MySQL 8 and HikariCP. MySQL stores metadata and job state, the local staging directory holds files while they sync, and the provider adapters send file contents through the B2 S3-compatible API and Google Drive API v3.

## Run tests

Start MySQL, point the configuration at a test database, and run:

```sh
mvn test
```

The suite includes MySQL integration tests. The live provider tests require test credentials and can create and delete test objects in the configured bucket or Drive account.
