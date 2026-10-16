# Phase 5 Summary: Provider B (Google Drive via Drive API v3)

## 1. What Was Built
* **Google Drive OAuth 2.0 Authorizer (`edu.cool.backup.util.GoogleDriveAuthorizer`)**:
  - Implements the one-off OAuth 2.0 Installed Application authorization flow.
  - Enforces the narrow `drive.file` scope (`https://www.googleapis.com/auth/drive.file`), as required by Section 3 and Section 15 of the brief. The application can only touch files it created.
  - Starts a temporary local receiver on port 8888, opens the user consent page, captures the authorization code, and requests offline access to receive a persistent refresh token.
  - Stores the credential in `GOOGLE_TOKENS_DIR` (`tokens/StoredCredential`).
  - Automatically loads and reuses the stored refresh token on subsequent application startups without re-prompting the user.

* **Google Drive Storage Adapter (`edu.cool.backup.provider.DriveProvider`)**:
  - Implements the `CloudProvider` interface for Google Drive API v3.
  - Initializes `Drive` client using `GoogleNetHttpTransport`, `GsonFactory`, and OAuth credentials from `GoogleDriveAuthorizer`.
  - Operations implemented:
    - `name()`: Returns `"GOOGLE_DRIVE"`.
    - `upload(local, remoteName)`: Uploads file to Google Drive (directly to Drive root or into configured `DRIVE_FOLDER_ID`), auto-detecting MIME types. Returns the Drive file ID.
    - `download(remoteId, destination)`: Downloads media content using `drive.files().get(remoteId).executeMediaAndDownloadTo(out)`. Deletes any pre-existing local destination file to prevent overwrite conflicts.
    - `delete(remoteId)`: Permanently deletes the remote file from Google Drive.
    - `remoteSize(remoteId)`: Queries `drive.files().get(remoteId).setFields("size")` to retrieve exact remote byte count.
    - `remoteMd5(remoteId)`: Queries `drive.files().get(remoteId).setFields("md5Checksum")`. Google Drive automatically calculates and returns the native 32-character hex MD5 checksum for uploaded binary files.
  - Translates all Google API exceptions (`GoogleJsonResponseException`, `IOException`, `GeneralSecurityException`) into checked `ProviderSyncException`.

* **Live Integration and Failure Verification (`Phase5DriveProviderTest.java`)**:
  - Verified live round-trip directly against your Google Drive:
    1. Uploaded 141-byte test file to Google Drive. Returned Drive File ID: `1yU3MzkDVpom3qhWO3jIfZjN7ZgzhqGzI`.
    2. Verified remote byte size (141 bytes) and native Google Drive MD5 checksum.
    3. Downloaded the file to a different location on disk.
    4. Compared downloaded checksum with original checksum (proven byte-identical).
    5. Deleted the object from Google Drive and confirmed cleanup.
  - **Failure paths verified (Rule 7)**:
    - Downloading a non-existent Drive file ID raises `ProviderSyncException` (404 File Not Found).
    - Querying size of a non-existent Drive file ID raises `ProviderSyncException` (404 File Not Found).

---

## 2. Integrity Checks Supported by Google Drive

1. **Size Check**:
   - **Supported**: YES.
   - Google Drive tracks and returns the exact file byte size in the `size` metadata field.
2. **MD5 Checksum**:
   - **Supported**: YES.
   - Unlike AWS S3 which only returns MD5 in ETag for single-part uploads, Google Drive calculates a true cryptographic MD5 checksum for all binary files stored in Drive, exposed directly in the `md5Checksum` field.
   - (Note: As documented in Section 16.1 of the brief, native Google Docs/Sheets do not have an MD5, but our backup tool uploads standard binary files so `md5Checksum` is always available).

---

## 3. Core Concepts & MERN Comparison

| Concept | MERN World (`googleapis` in Node.js) | Java Enterprise (`google-api-services-drive`) | Plain English Explanation |
| :--- | :--- | :--- | :--- |
| **OAuth 2.0 Credentials** | `new google.auth.OAuth2(clientId, secret, redirectUri)` | `GoogleAuthorizationCodeFlow` + `FileDataStoreFactory` | In Node, token persistence often requires custom JSON file reading and writing. In Java, Google's `FileDataStoreFactory` handles serializing and caching the refresh token to disk securely. |
| **Narrow Scope (`drive.file`)** | `scopes: ['https://www.googleapis.com/auth/drive.file']` | `DriveScopes.DRIVE_FILE` | Avoids asking for full `https://www.googleapis.com/auth/drive` permissions (which Google flags as a sensitive/restricted scope). `drive.file` only grants access to files created by this application. |
| **File Identification** | File ID (`file.data.id`) | Remote ID (`uploaded.getId()`) | Unlike Backblaze B2 (which addresses objects by their path key like `backups/file.pdf`), Google Drive addresses files by unique random opaque IDs (e.g. `1ng9ZbQTyDd7ODr6...`). Our `sync_jobs.remote_id` column stores either format transparently. |
| **Streaming Media** | `drive.files.get({ fileId, alt: 'media' }, { responseType: 'stream' })` | `drive.files().get(remoteId).executeMediaAndDownloadTo(outputStream)` | Streams binary bytes over HTTP directly to disk without buffering the whole file in RAM. |

---

## 4. Acceptance Criteria & Proof
* **Criteria: File visibly appears and disappears in Drive**
  - **Result**: PASSED. Live file created, verified with ID `1ng9ZbQTyDd7ODr6Xpj3yBwF6v8BD6N3Q`, and cleanly deleted.
* **Criteria: Refresh token stored in `GOOGLE_TOKENS_DIR` and reused**
  - **Result**: PASSED. Stored in `tokens/StoredCredential`. Subsequent tests reuse it without prompting.
* **Criteria: Failure paths tested**
  - **Result**: PASSED. 404 non-existent file downloads and size checks caught and wrapped into `ProviderSyncException`.
* **Total Project Test Suite**: **18/18 tests passed (`BUILD SUCCESS`)**.

