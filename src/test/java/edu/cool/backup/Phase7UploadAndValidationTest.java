package edu.cool.backup;

import edu.cool.backup.dao.BackupFileDAO;
import edu.cool.backup.dao.SyncJobDAO;
import edu.cool.backup.dao.UserDAO;
import edu.cool.backup.exception.BackupException;
import edu.cool.backup.exception.DisallowedFileTypeException;
import edu.cool.backup.exception.FileTooLargeException;
import edu.cool.backup.model.BackupFile;
import edu.cool.backup.model.SyncJob;
import edu.cool.backup.model.SyncJob.SyncStatus;
import edu.cool.backup.model.User;
import edu.cool.backup.service.FileValidator;
import edu.cool.backup.service.LocalFolderWatcher;
import edu.cool.backup.util.ChecksumUtil;
import edu.cool.backup.util.ConfigLoader;
import edu.cool.backup.util.DbConnectionManager;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.FileWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Phase 7: Upload, Validation, Staging, and Watcher Tests")
class Phase7UploadAndValidationTest {

    private static User testUser;
    private static BackupFileDAO backupFileDAO;
    private static SyncJobDAO syncJobDAO;

    @BeforeAll
    static void setUp() throws Exception {
        DbConnectionManager.initSchema();
        UserDAO userDAO = new UserDAO();
        testUser = userDAO.register("Upload Test User", "uploader_" + UUID.randomUUID().toString().substring(0, 8) + "@test.com", "Password123!");
        backupFileDAO = new BackupFileDAO();
        syncJobDAO = new SyncJobDAO();
    }

    @AfterAll
    static void tearDown() {
        DbConnectionManager.shutdown();
    }

    @Test
    @DisplayName("Verify FileValidator correctly accepts valid extensions and sizes")
    void testFileValidatorAcceptsValidFiles() throws BackupException {
        FileValidator validator = new FileValidator(20 * 1024 * 1024L, Set.of("pdf", "docx", "png", "jpg", "txt", "zip", "csv"));

        // Valid files should not throw exceptions
        assertDoesNotThrow(() -> validator.validate("report.pdf", 1024L));
        assertDoesNotThrow(() -> validator.validate("photo.PNG", 500000L));
        assertDoesNotThrow(() -> validator.validate("data.csv", 2000L));
    }

    @Test
    @DisplayName("Verify failure path: Oversized files throw FileTooLargeException with clear message")
    void testFileValidatorRejectsOversizedFile() {
        FileValidator validator = new FileValidator(1000L, Set.of("pdf", "txt"));

        FileTooLargeException ex = assertThrows(FileTooLargeException.class, () ->
                validator.validate("huge.pdf", 1001L));

        assertTrue(ex.getMessage().contains("the limit is 1000 bytes"),
                "Exception message must state the limit and file size");
    }

    @Test
    @DisplayName("Verify failure path: Disallowed extensions throw DisallowedFileTypeException")
    void testFileValidatorRejectsDisallowedExtension() {
        FileValidator validator = new FileValidator(10 * 1024 * 1024L, Set.of("pdf", "txt"));

        DisallowedFileTypeException ex = assertThrows(DisallowedFileTypeException.class, () ->
                validator.validate("malicious.exe", 500L));

        assertTrue(ex.getMessage().contains("Files of type .exe are not allowed"),
                "Exception message must clearly state the disallowed extension");
    }

    @Test
    @DisplayName("Verify path traversal sanitization via FileValidator.safeName()")
    void testSafeNameSanitizesPathTraversal() {
        assertEquals("document.pdf", FileValidator.safeName("../../secret/document.pdf"));
        assertEquals("test.txt", FileValidator.safeName("C:\\Windows\\System32\\test.txt"));
        assertEquals("archive.zip", FileValidator.safeName("archive.zip"));
    }

    @Test
    @DisplayName("Verify upload and staging flow: 1 backup_files row and 2 PENDING sync_jobs rows created in MySQL")
    void testStagingAndDatabaseInsertion() throws Exception {
        // Create local payload
        File tempUpload = File.createTempFile("sample_upload_", ".txt");
        try (FileWriter writer = new FileWriter(tempUpload)) {
            writer.write("Multi-Cloud DR Test - Staging Content\n");
            writer.write("Unique Token: " + UUID.randomUUID() + "\n");
        }

        String safeName = tempUpload.getName();
        long size = tempUpload.length();
        String md5 = ChecksumUtil.md5Hex(tempUpload);

        // Stage file
        String stagingDir = ConfigLoader.get("STAGING_DIR", "./staging");
        new File(stagingDir).mkdirs();
        String storedName = UUID.randomUUID() + "_" + safeName;
        File stagedFile = new File(stagingDir, storedName);
        Files.copy(tempUpload.toPath(), stagedFile.toPath());

        // Insert into database
        BackupFile backup = backupFileDAO.insert(testUser.userId(), safeName, storedName, size, md5, stagedFile.getAbsolutePath());
        assertNotNull(backup);
        assertTrue(backup.fileId() > 0);

        // Insert 2 PENDING sync jobs
        SyncJob jobB2 = syncJobDAO.createJob(backup.fileId(), "B2");
        SyncJob jobDrive = syncJobDAO.createJob(backup.fileId(), "GOOGLE_DRIVE");

        assertNotNull(jobB2);
        assertNotNull(jobDrive);
        assertEquals(SyncStatus.PENDING, jobB2.status());
        assertEquals(SyncStatus.PENDING, jobDrive.status());

        // Verify rows in MySQL
        List<SyncJob> jobsInDb = syncJobDAO.findByFileId(backup.fileId());
        assertEquals(2, jobsInDb.size(), "Each backup file must have exactly two sync jobs in MySQL");

        assertTrue(jobsInDb.stream().anyMatch(j -> j.provider().equals("B2") && j.status() == SyncStatus.PENDING));
        assertTrue(jobsInDb.stream().anyMatch(j -> j.provider().equals("GOOGLE_DRIVE") && j.status() == SyncStatus.PENDING));

        // Staging copy checks
        assertTrue(backup.hasStagingCopy(), "Staging copy should physically exist on disk");
        assertTrue(backup.deleteStagingCopy(), "deleteStagingCopy should delete physical file");
        assertFalse(backup.hasStagingCopy(), "Staging copy should no longer exist after deletion");

        // Clean up temp file
        tempUpload.delete();
    }

    @Test
    @DisplayName("Verify LocalFolderWatcher automatically stages new files and creates database rows")
    void testLocalFolderWatcherIngestion() throws Exception {
        Path tempWatched = Files.createTempDirectory("test_watched_folder_");
        LocalFolderWatcher watcher = new LocalFolderWatcher(tempWatched, testUser.userId());

        // Create new file in watched directory
        File newFile = new File(tempWatched.toFile(), "auto_watch_test.txt");
        try (FileWriter writer = new FileWriter(newFile)) {
            writer.write("Auto-watched content payload\n");
            writer.write("ID: " + UUID.randomUUID() + "\n");
        }

        // Process file through watcher
        watcher.processNewFile(newFile);

        // Check that backup file was recorded in database for this user
        List<BackupFile> userFiles = backupFileDAO.findByUserId(testUser.userId());
        assertTrue(userFiles.stream().anyMatch(f -> f.originalName().equals("auto_watch_test.txt")),
                "LocalFolderWatcher must create a backup record in MySQL for the new file");

        // Clean up
        newFile.delete();
        Files.deleteIfExists(tempWatched);
    }
}

