# Phase 3 Summary: Checked Exceptions Hierarchy and CloudProvider Interface

## 1. What Was Built
* **Checked Exception Hierarchy (`edu.cool.backup.exception`)**:
  - `BackupException`: Base checked exception extending `java.lang.Exception`.
  - `ProviderSyncException`: Raised on cloud network drops, API quotas, authentication errors, or missing files. Supports cause-chaining (`Throwable cause`).
  - `ChecksumMismatchException`: Raised when data integrity fails (MD5 hash mismatch or byte size mismatch). Contains `fileName`, `expected`, and `actual`.
  - `FileTooLargeException`: Raised by file validation when uploaded bytes exceed limit. Contains `fileName`, `sizeBytes`, and `maxBytes`.
  - `DisallowedFileTypeException`: Raised when extension is not permitted. Contains `fileName` and `extension`.
  - `RestoreFailedException`: Raised when all available cloud providers fail or return corrupted data during disaster recovery. Contains `fileName`.

* **CloudProvider Interface (`edu.cool.backup.provider.CloudProvider`)**:
  - The universal contract for all cloud storage adapters:
    - `String name()`: Provider identifier (`"B2"` or `"GOOGLE_DRIVE"`).
    - `String upload(File local, String remoteName) throws ProviderSyncException`: Uploads file and returns provider's remote ID (object key or Drive file ID).
    - `void download(String remoteId, File destination) throws ProviderSyncException`: Downloads remote file to disk.
    - `void delete(String remoteId) throws ProviderSyncException`: Deletes remote file.
    - `long remoteSize(String remoteId) throws ProviderSyncException`: Returns file size in bytes from provider metadata.
    - `String remoteMd5(String remoteId) throws ProviderSyncException`: Returns MD5 hex if supported, or `null`.

* **Verification Tests (`Phase3InterfaceAndExceptionTest.java`)**:
  - Proves `BackupException` is a checked exception (`Exception.class` vs `RuntimeException.class`).
  - Proves exception message formatting and cause propagation.
  - Proves polymorphic dispatch across `CloudProvider` implementations.
  - Proves **failure path** (Rule 7): throws and catches `ProviderSyncException` when a provider fails.

---

## 2. Why an Interface is Used (Plain-English & MERN Comparison)

### The Cloud Problem: Vendor Lock-in & Tight Coupling
In a typical naive Node/Express app, you might see code like:
```javascript
// BAD: Tightly coupled to AWS SDK
const s3 = new S3Client(...);
await s3.send(new PutObjectCommand({ Bucket: 'my-bucket', Key: filename, Body: fileStream }));
```
If you ever want to add Google Drive or Backblaze B2, you have to rewrite the upload endpoint, the retry handler, and the restore handler because they are tightly coupled to AWS-specific function signatures and parameters.

### The Solution: The Strategy Pattern (`CloudProvider` Interface)
In Java, an `interface` defines **what** a provider must do, not **how** it does it:
```
           +-----------------------------+
           |   CloudProvider Interface   |
           +-----------------------------+
             ^                         ^
             | implements              | implements
+-------------------------+   +-------------------------------+
|       B2Provider        |   |         DriveProvider         |
| (Speaks AWS S3 REST API)|   | (Speaks Google Drive v3 JSON) |
+-------------------------+   +-------------------------------+
```

The rest of the system (`SyncOrchestrator`, `RestoreService`, Servlets) only ever knows about `CloudProvider`:
```java
// The orchestrator has NO idea which cloud this is.
// It just calls upload and download.
for (CloudProvider p : providers.values()) {
    String remoteId = p.upload(localFile, storedName);
}
```
**Why this matters for your course & architecture:**
1. **Zero-Code-Change Extensibility**: You can add Cloudflare R2, AWS S3, or Azure Blob Storage tomorrow by writing a single new adapter class. The orchestrator, retry logic, database sync jobs, and UI will work without changing a single line of code.
2. **Easy Testing (Mocking)**: In unit tests, we don't have to connect to real clouds or spend money on network calls. We pass an in-memory `MockCloudProvider` that implements `CloudProvider`, making tests run in 0.05 seconds.

---

## 3. Why Checked Exceptions? (MERN vs Java EE)

| JavaScript / Node.js (MERN) | Java EE (This Project) | Why Java Uses Checked Exceptions Here |
| :--- | :--- | :--- |
| Any function can throw any error at runtime (`throw new Error(...)`). The compiler never checks whether you wrapped it in `try / catch`. | Subclasses of `java.lang.Exception` are **checked exceptions**. Java's compiler strictly rejects the code unless every call to `p.upload()` is enclosed in `try-catch` or declared as `throws`. | In cloud computing, network timeouts and API errors are not programmer bugs—they are **normal expected conditions**. Checked exceptions make it physically impossible for a developer to forget error handling. |
| In Express, unhandled errors crash the process or leave requests hanging. | If a cloud provider fails, the compiler forces the orchestrator to catch `ProviderSyncException`, log the error, and schedule a retry. | Guaranteed reliability: failure paths are enforced at compile time. |

---

## 4. Acceptance Criteria & Proof
* **Criteria: Compiles cleanly targeting Java 17**
  - **Result**: PASSED. Compiled 15 source files and 3 test files without errors.
* **Criteria: Plain-English explanation of why an interface is used**
  - **Result**: Documented above and ready for viva defense.
* **Criteria: Failure paths tested**
  - **Result**: PASSED. Tested checked exception throwing, message formatting, and cause chaining.
* **Regression suite**: 12/12 tests passing (`BUILD SUCCESS`).

