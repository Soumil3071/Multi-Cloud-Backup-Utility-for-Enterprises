package edu.cool.backup;

import edu.cool.backup.exception.ProviderSyncException;
import edu.cool.backup.provider.B2Provider;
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
import java.io.IOException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@DisplayName("Phase 4: Backblaze B2 Provider Round-Trip and Verification Tests")
class Phase4B2ProviderTest {

    private static final Logger log = LoggerFactory.getLogger(Phase4B2ProviderTest.class);

    private B2Provider provider;
    private File localFile;
    private File downloadedFile;
    private String remoteKey;

    @BeforeEach
    void setUp() throws IOException {
        // Check if B2 credentials are configured
        String keyId = ConfigLoader.get("B2_KEY_ID");
        String appKey = ConfigLoader.get("B2_APP_KEY");
        String bucket = ConfigLoader.get("B2_BUCKET");

        assumeTrue(keyId != null && !keyId.isBlank() && !keyId.equals("your_key_id"),
                "Skipping live B2 test: B2_KEY_ID not configured in config.properties");
        assumeTrue(appKey != null && !appKey.isBlank() && !appKey.equals("your_application_key"),
                "Skipping live B2 test: B2_APP_KEY not configured in config.properties");
        assumeTrue(bucket != null && !bucket.isBlank() && !bucket.equals("your_bucket_name"),
                "Skipping live B2 test: B2_BUCKET not configured in config.properties");

        provider = new B2Provider();

        // Create a local test file with unique content
        localFile = File.createTempFile("b2_test_", ".txt");
        try (FileWriter writer = new FileWriter(localFile)) {
            writer.write("Multi-Cloud Backup & DR Tool - Phase 4 B2 Test Payload\n");
            writer.write("Unique Token: " + UUID.randomUUID() + "\n");
            writer.write("Timestamp: " + System.currentTimeMillis() + "\n");
        }

        remoteKey = "test-phase4-" + UUID.randomUUID() + ".txt";
    }

    @AfterEach
    void tearDown() {
        if (localFile != null && localFile.exists()) {
            localFile.delete();
        }
        if (downloadedFile != null && downloadedFile.exists()) {
            downloadedFile.delete();
        }
        if (provider != null) {
            // Clean up any remaining remote object
            try {
                if (remoteKey != null) {
                    provider.delete(remoteKey);
                }
            } catch (Exception ignored) {
            }
            provider.close();
        }
    }

    @Test
    @DisplayName("Verify complete B2 round-trip: upload -> size/MD5 verify -> download -> checksum match -> delete")
    void testCompleteB2RoundTrip() throws Exception {
        log.info("Starting B2 round-trip test for file: {}", localFile.getAbsolutePath());

        // 1. Calculate local MD5 checksum and size
        long expectedSize = localFile.length();
        String expectedMd5 = ChecksumUtil.md5Hex(localFile);
        assertNotNull(expectedMd5);
        assertEquals(32, expectedMd5.length(), "Local MD5 must be a 32-character hexadecimal string");

        // 2. Upload file to B2
        String returnedId = provider.upload(localFile, remoteKey);
        assertEquals(remoteKey, returnedId, "Returned remote ID should match the requested key");

        // 3. Verify remote metadata: size check
        long reportedSize = provider.remoteSize(remoteKey);
        assertEquals(expectedSize, reportedSize, "Remote reported size must match local file size");

        // 4. Verify remote metadata: MD5 / ETag check
        String reportedMd5 = provider.remoteMd5(remoteKey);
        log.info("B2 remoteSize: {} bytes, remoteMd5: {}", reportedSize, reportedMd5);
        if (reportedMd5 != null) {
            assertEquals(expectedMd5.toLowerCase(), reportedMd5.toLowerCase(),
                    "B2 reported MD5 ETag must match local MD5");
        } else {
            log.warn("B2 did not report MD5; integrity relies on byte size check during upload");
        }

        // 5. Download file to a different local path
        downloadedFile = File.createTempFile("b2_downloaded_", ".txt");
        provider.download(remoteKey, downloadedFile);
        assertTrue(downloadedFile.exists(), "Downloaded file must exist on disk");
        assertEquals(expectedSize, downloadedFile.length(), "Downloaded file length must match original");

        // 6. Prove restored file is byte-identical (checksum comparison)
        String downloadedMd5 = ChecksumUtil.md5Hex(downloadedFile);
        assertEquals(expectedMd5, downloadedMd5,
                "Restored file MD5 must be byte-identical to original uploaded file");

        // 7. Clean up: Delete from B2
        provider.delete(remoteKey);
        log.info("B2 round-trip completed successfully. Remote file deleted.");
    }

    @Test
    @DisplayName("Verify failure path: Downloading non-existent object throws ProviderSyncException")
    void testDownloadNonExistentObjectThrowsException() {
        String nonExistentKey = "definitely-non-existent-" + UUID.randomUUID() + ".bin";
        File destination = new File("test_non_existent.tmp");
        destination.deleteOnExit();

        ProviderSyncException ex = assertThrows(
                ProviderSyncException.class,
                () -> provider.download(nonExistentKey, destination),
                "Downloading a non-existent object must throw ProviderSyncException"
        );

        assertTrue(ex.getMessage().contains("B2 failed during: downloading object"),
                "Exception message must clearly indicate B2 download failure");
    }

    @Test
    @DisplayName("Verify failure path: Fetching size of non-existent object throws ProviderSyncException")
    void testRemoteSizeNonExistentObjectThrowsException() {
        String nonExistentKey = "definitely-non-existent-" + UUID.randomUUID() + ".bin";

        ProviderSyncException ex = assertThrows(
                ProviderSyncException.class,
                () -> provider.remoteSize(nonExistentKey),
                "Querying remoteSize of a non-existent object must throw ProviderSyncException"
        );

        assertTrue(ex.getMessage().contains("B2 failed during: fetching size"),
                "Exception message must clearly indicate size retrieval failure");
    }
}

