package edu.cool.backup;

import edu.cool.backup.exception.ProviderSyncException;
import edu.cool.backup.provider.DriveProvider;
import edu.cool.backup.util.ChecksumUtil;
import edu.cool.backup.util.ConfigLoader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileWriter;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@DisplayName("Phase 5: Google Drive Provider Round-Trip and Verification Tests")
class Phase5DriveProviderTest {

    private static final Logger log = LoggerFactory.getLogger(Phase5DriveProviderTest.class);

    private DriveProvider provider;
    private File localFile;
    private File downloadedFile;
    private String remoteId;

    @BeforeEach
    void setUp() throws Exception {
        String secretPath = ConfigLoader.get("GOOGLE_CLIENT_SECRET_PATH", "client_secret.json");
        String tokensDirPath = ConfigLoader.get("GOOGLE_TOKENS_DIR", "tokens");

        File secretFile = new File(secretPath);
        File tokensDir = new File(tokensDirPath);

        // Skip live tests if client_secret.json is missing or not yet authorized
        assumeTrue(secretFile.exists(), "Skipping Google Drive test: client_secret.json missing");
        assumeTrue(tokensDir.exists() && tokensDir.list() != null && tokensDir.list().length > 0,
                "Skipping Google Drive test: tokens/ directory not yet authorized. Run GoogleDriveAuthorizer first.");

        provider = new DriveProvider();

        // Create test payload
        localFile = File.createTempFile("drive_test_", ".txt");
        try (FileWriter writer = new FileWriter(localFile)) {
            writer.write("Multi-Cloud Backup & DR Tool - Phase 5 Google Drive Test Payload\n");
            writer.write("Unique Token: " + UUID.randomUUID() + "\n");
            writer.write("Timestamp: " + System.currentTimeMillis() + "\n");
        }
    }

    @AfterEach
    void tearDown() {
        if (localFile != null && localFile.exists()) {
            localFile.delete();
        }
        if (downloadedFile != null && downloadedFile.exists()) {
            downloadedFile.delete();
        }
        if (provider != null && remoteId != null) {
            try {
                provider.delete(remoteId);
                log.info("Cleaned up Google Drive file ID: {}", remoteId);
            } catch (Exception ignored) {
            }
        }
    }

    @Test
    @DisplayName("Verify complete Google Drive round-trip: upload -> size/MD5 verify -> download -> checksum match -> delete")
    void testCompleteGoogleDriveRoundTrip() throws Exception {
        log.info("Starting Google Drive round-trip test for file: {}", localFile.getAbsolutePath());

        // 1. Calculate local MD5 checksum and size
        long expectedSize = localFile.length();
        String expectedMd5 = ChecksumUtil.md5Hex(localFile);
        assertNotNull(expectedMd5);
        assertEquals(32, expectedMd5.length(), "Local MD5 must be a 32-character hexadecimal string");

        String remoteName = "test-phase5-" + UUID.randomUUID() + ".txt";

        // 2. Upload to Google Drive
        remoteId = provider.upload(localFile, remoteName);
        assertNotNull(remoteId, "Returned Drive remote ID must not be null");
        assertFalse(remoteId.isBlank(), "Returned Drive remote ID must not be blank");
        log.info("Uploaded to Google Drive with ID: {}", remoteId);

        // 3. Verify remote size
        long reportedSize = provider.remoteSize(remoteId);
        assertEquals(expectedSize, reportedSize, "Remote reported size must match local file size");

        // 4. Verify remote MD5 checksum (Google Drive calculates MD5 natively for binary files)
        String reportedMd5 = provider.remoteMd5(remoteId);
        assertNotNull(reportedMd5, "Google Drive should report md5Checksum for binary uploaded files");
        assertEquals(expectedMd5.toLowerCase(), reportedMd5.toLowerCase(),
                "Google Drive reported MD5 must match local file MD5");

        // 5. Download file to a different local location
        downloadedFile = File.createTempFile("drive_downloaded_", ".txt");
        provider.download(remoteId, downloadedFile);
        assertTrue(downloadedFile.exists(), "Downloaded file must exist on disk");
        assertEquals(expectedSize, downloadedFile.length(), "Downloaded file size must match original");

        // 6. Prove restored file is byte-identical
        String downloadedMd5 = ChecksumUtil.md5Hex(downloadedFile);
        assertEquals(expectedMd5, downloadedMd5, "Restored file MD5 must match original uploaded file");

        // 7. Clean up: Delete from Google Drive
        provider.delete(remoteId);
        log.info("Google Drive round-trip completed successfully. Remote file deleted.");
        remoteId = null; // Prevent secondary deletion in tearDown
    }

    @Test
    @DisplayName("Verify failure path: Downloading non-existent Drive file throws ProviderSyncException")
    void testDownloadNonExistentDriveFileThrowsException() {
        String nonExistentDriveId = "1a2b3c4d5e6f_nonexistent_" + UUID.randomUUID();
        File destination = new File("test_drive_non_existent.tmp");
        destination.deleteOnExit();

        ProviderSyncException ex = assertThrows(
                ProviderSyncException.class,
                () -> provider.download(nonExistentDriveId, destination),
                "Downloading non-existent Drive file must throw ProviderSyncException"
        );

        assertTrue(ex.getMessage().contains("GOOGLE_DRIVE failed during: downloading file ID"),
                "Exception message must clearly indicate Google Drive download failure");
    }

    @Test
    @DisplayName("Verify failure path: Fetching size of non-existent Drive file throws ProviderSyncException")
    void testRemoteSizeNonExistentDriveFileThrowsException() {
        String nonExistentDriveId = "1a2b3c4d5e6f_nonexistent_" + UUID.randomUUID();

        ProviderSyncException ex = assertThrows(
                ProviderSyncException.class,
                () -> provider.remoteSize(nonExistentDriveId),
                "Fetching size of non-existent Drive file must throw ProviderSyncException"
        );

        assertTrue(ex.getMessage().contains("GOOGLE_DRIVE failed during: fetching size for file ID"),
                "Exception message must clearly indicate Google Drive size retrieval failure");
    }
}

