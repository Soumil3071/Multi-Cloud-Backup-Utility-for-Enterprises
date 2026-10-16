package edu.cool.backup;

import edu.cool.backup.exception.*;
import edu.cool.backup.provider.CloudProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Phase 3: Exceptions Hierarchy and CloudProvider Interface Contract Tests")
class Phase3InterfaceAndExceptionTest {

    @Test
    @DisplayName("Verify checked exception hierarchy inheritance and types")
    void testExceptionHierarchy() {
        assertTrue(Exception.class.isAssignableFrom(BackupException.class),
                "BackupException must be a checked exception (inherits directly from java.lang.Exception)");
        assertFalse(RuntimeException.class.isAssignableFrom(BackupException.class),
                "BackupException must NOT be an unchecked RuntimeException");

        assertTrue(BackupException.class.isAssignableFrom(ProviderSyncException.class));
        assertTrue(BackupException.class.isAssignableFrom(ChecksumMismatchException.class));
        assertTrue(BackupException.class.isAssignableFrom(FileTooLargeException.class));
        assertTrue(BackupException.class.isAssignableFrom(DisallowedFileTypeException.class));
        assertTrue(BackupException.class.isAssignableFrom(RestoreFailedException.class));
    }

    @Test
    @DisplayName("Verify exception messages and properties")
    void testExceptionDetails() {
        // 1. FileTooLargeException
        FileTooLargeException ftle = new FileTooLargeException("large_video.mp4", 25000000L, 20971520L);
        assertEquals("large_video.mp4", ftle.getFileName());
        assertEquals(25000000L, ftle.getSizeBytes());
        assertEquals(20971520L, ftle.getMaxBytes());
        assertTrue(ftle.getMessage().contains("the limit is 20971520 bytes"));

        // 2. DisallowedFileTypeException
        DisallowedFileTypeException dfte = new DisallowedFileTypeException("script.sh", "sh");
        assertEquals("script.sh", dfte.getFileName());
        assertEquals("sh", dfte.getExtension());
        assertTrue(dfte.getMessage().contains("Files of type .sh are not allowed"));

        // 3. ChecksumMismatchException
        ChecksumMismatchException cme = new ChecksumMismatchException("doc.pdf", "abc123expected", "xyz789actual");
        assertEquals("doc.pdf", cme.getFileName());
        assertEquals("abc123expected", cme.getExpected());
        assertEquals("xyz789actual", cme.getActual());
        assertTrue(cme.getMessage().contains("expected=abc123expected"));

        // 4. ProviderSyncException with cause chaining
        IOException networkError = new IOException("Connection timed out");
        ProviderSyncException pse = new ProviderSyncException("B2", "uploading chunk", networkError);
        assertSame(networkError, pse.getCause(), "Root cause should be chained and accessible");
        assertTrue(pse.getMessage().contains("B2 failed during: uploading chunk"));

        // 5. RestoreFailedException
        RestoreFailedException rfe = new RestoreFailedException("critical_report.pdf");
        assertEquals("critical_report.pdf", rfe.getFileName());
        assertTrue(rfe.getMessage().contains("Could not restore critical_report.pdf from any provider"));
    }

    @Test
    @DisplayName("Verify CloudProvider interface contract and polymorphic dispatch")
    void testCloudProviderInterfaceContract() throws Exception {
        // Create an in-memory test provider implementing the exact CloudProvider contract
        CloudProvider mockProvider = new InMemoryTestProvider("MOCK_B2");

        assertEquals("MOCK_B2", mockProvider.name());

        File dummyFile = File.createTempFile("test_upload", ".txt");
        dummyFile.deleteOnExit();

        String remoteId = mockProvider.upload(dummyFile, "backup-uuid-123.txt");
        assertNotNull(remoteId);
        assertEquals("mock-key-backup-uuid-123.txt", remoteId);

        assertEquals(1024L, mockProvider.remoteSize(remoteId));
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", mockProvider.remoteMd5(remoteId));

        File downloadTarget = File.createTempFile("test_download", ".txt");
        downloadTarget.deleteOnExit();
        mockProvider.download(remoteId, downloadTarget);

        mockProvider.delete(remoteId);
        assertEquals(0L, mockProvider.remoteSize(remoteId));
    }

    @Test
    @DisplayName("Verify failure path: CloudProvider raises checked ProviderSyncException on failure")
    void testCloudProviderFailurePath() {
        CloudProvider failingProvider = new FailingTestProvider("BROKEN_DRIVE");

        File dummyFile = new File("dummy.txt");

        ProviderSyncException ex = assertThrows(
                ProviderSyncException.class,
                () -> failingProvider.upload(dummyFile, "test.txt"),
                "Upload against failing provider must throw checked ProviderSyncException"
        );

        assertTrue(ex.getMessage().contains("BROKEN_DRIVE failed during: upload"));
        assertNotNull(ex.getCause());
    }

    // --- Test Implementations for Interface Contract Verification ---

    private static class InMemoryTestProvider implements CloudProvider {
        private final String name;
        private final Map<String, Long> sizes = new HashMap<>();

        InMemoryTestProvider(String name) {
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public String upload(File local, String remoteName) {
            String remoteId = "mock-key-" + remoteName;
            sizes.put(remoteId, 1024L);
            return remoteId;
        }

        @Override
        public void download(String remoteId, File destination) {
            // Simulated download
        }

        @Override
        public void delete(String remoteId) {
            sizes.remove(remoteId);
        }

        @Override
        public long remoteSize(String remoteId) {
            return sizes.getOrDefault(remoteId, 0L);
        }

        @Override
        public String remoteMd5(String remoteId) {
            return "d41d8cd98f00b204e9800998ecf8427e";
        }
    }

    private static class FailingTestProvider implements CloudProvider {
        private final String name;

        FailingTestProvider(String name) {
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public String upload(File local, String remoteName) throws ProviderSyncException {
            throw new ProviderSyncException(name, "upload", new IOException("Simulated network drop"));
        }

        @Override
        public void download(String remoteId, File destination) throws ProviderSyncException {
            throw new ProviderSyncException(name, "download", new IOException("File not found 404"));
        }

        @Override
        public void delete(String remoteId) throws ProviderSyncException {
            throw new ProviderSyncException(name, "delete", new IOException("Permission denied"));
        }

        @Override
        public long remoteSize(String remoteId) throws ProviderSyncException {
            throw new ProviderSyncException(name, "remoteSize", new IOException("Quota exceeded"));
        }

        @Override
        public String remoteMd5(String remoteId) throws ProviderSyncException {
            throw new ProviderSyncException(name, "remoteMd5", new IOException("Checksum service unavailable"));
        }
    }
}

