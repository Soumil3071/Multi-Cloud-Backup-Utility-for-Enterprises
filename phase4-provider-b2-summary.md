# Phase 4 Summary: Provider A (Backblaze B2 via S3-Compatible API)

## 1. What Was Built
* **Checksum Utility (`edu.cool.backup.util.ChecksumUtil`)**:
  - Computes standard 32-character lowercase hex MD5 checksums of files and input streams using Java's built-in `MessageDigest`.
  - Uses buffered streaming (8 KB chunks) so memory usage remains minimal even when hashing large files.
* **Backblaze B2 Storage Adapter (`edu.cool.backup.provider.B2Provider`)**:
  - Implements the `CloudProvider` interface using AWS SDK for Java v2 (`software.amazon.awssdk.services.s3.S3Client`).
  - Configures Backblaze B2 endpoint override (`B2_ENDPOINT`), bucket region (`B2_REGION`), application credentials (`B2_KEY_ID`, `B2_APP_KEY`), and forces `pathStyleAccessEnabled(true)`.
  - Operations implemented:
    - `name()`: Returns `"B2"`.
    - `upload(local, remoteName)`: Sends file to B2 bucket using `PutObjectRequest`.
    - `download(remoteId, destination)`: Downloads file from B2 using `GetObjectRequest` with destination preparation to avoid overwrite conflicts.
    - `delete(remoteId)`: Removes remote object using `DeleteObjectRequest`.
    - `remoteSize(remoteId)`: Queries remote object headers via `HeadObjectRequest` to inspect `contentLength()`.
    - `remoteMd5(remoteId)`: Extracts the S3 `eTag()`, strips quotation marks, verifies it matches 32 hex characters, and returns the MD5 hash.
  - Translates all low-level AWS/B2 SDK errors (`S3Exception`, `AwsServiceException`, `SdkException`) into the application's checked `ProviderSyncException`.
* **Live Integration and Failure Verification (`Phase4B2ProviderTest.java`)**:
  - Live round-trip tested against your actual Backblaze B2 bucket:
    1. Uploaded 131-byte test payload.
    2. Verified remote size (131 bytes) and remote MD5 match local checksum.
    3. Downloaded the object to an independent location.
    4. Compared downloaded checksum with original checksum (proven byte-identical).
    5. Deleted the object from B2 and verified cleanup.
  - **Failure paths verified (Rule 7)**:
    - Downloading a non-existent key throws `ProviderSyncException` (404 Key not found).
    - Querying size of a non-existent key throws `ProviderSyncException` (404 Not Found).

---

## 2. Integrity Checks Supported by Backblaze B2

As required by Section 12, Phase 4:
1. **Size Check**:
   - **Supported**: YES.
   - B2 returns the exact byte count via HTTP `Content-Length` header on both `headObject` and `getObject`.
2. **MD5 / ETag Check**:
   - **Supported**: YES (for single-part uploads under 20 MB).
   - In B2's S3-compatible API, single-part `PutObject` calls return the MD5 hash as the object's `ETag` (e.g. `"38f9082b34af86aef5167b81801ab07c"`).
   - `B2Provider.remoteMd5()` strips quotes and verifies that it is exactly a 32-character hexadecimal string before returning it.
   - For multipart uploads (or if a provider doesn't report MD5), `remoteMd5()` gracefully returns `null`, and integrity is verified by size after upload and full MD5 hashing upon restore.

---

## 3. Core Concepts & MERN Comparison

| Concept | MERN World (`@aws-sdk/client-s3` in Node) | Java EE / AWS SDK v2 (`S3Client`) | Plain English Explanation |
| :--- | :--- | :--- | :--- |
| **S3 API Compatibility** | `new S3Client({ endpoint: process.env.B2_ENDPOINT, forcePathStyle: true })` | `S3Client.builder().endpointOverride(...).serviceConfiguration(S3Configuration.builder().pathStyleAccessEnabled(true).build())` | Backblaze B2, Cloudflare R2, MinIO, and AWS S3 all implement the exact same REST API standard invented by Amazon S3. By changing only the endpoint URL and keys, the exact same code works on any S3-compatible cloud without vendor lock-in. |
| **Path-Style Access** | `forcePathStyle: true` | `pathStyleAccessEnabled(true)` | Virtual-hosted style URLs look like `https://bucket-name.s3.amazonaws.com/key`. Path-style URLs look like `https://s3.region.backblazeb2.com/bucket-name/key`. B2 requires path-style access. |
| **Stream Hashing** | `crypto.createHash('md5')` | `MessageDigest.getInstance("MD5")` | Creates an cryptographic hash by feeding bytes through an 8KB buffer without loading the whole file into RAM at once. |
| **SDK Exception Wrapping** | `try { ... } catch (err) { throw new CustomError(err.message) }` | `try { ... } catch (SdkException e) { throw new ProviderSyncException("B2", "operation", e); }` | Checked exception translation: isolates third-party SDK types from our core business logic so the orchestrator doesn't need to import AWS SDK classes. |

---

## 4. Acceptance Criteria & Proof
* **Criteria: Round trip proven, not just upload**
  - **Result**: PASSED.
  - **Live Proof**:
    - Local file MD5: `38f9082b34af86aef5167b81801ab07c` (131 bytes)
    - Remote B2 reported size: `131 bytes`
    - Remote B2 reported ETag/MD5: `38f9082b34af86aef5167b81801ab07c`
    - Downloaded file MD5: `38f9082b34af86aef5167b81801ab07c` (Byte-identical)
    - Remote object cleanup: Deleted successfully.
* **Criteria: Documented B2 checks (size, ETag/MD5)**
  - **Result**: Documented above in Section 2.
* **Criteria: Failure paths tested**
  - **Result**: PASSED. Downloading or inspecting non-existent keys throws `ProviderSyncException`.
* **Full Test Suite Status**: 15/15 tests passing (`BUILD SUCCESS`).

