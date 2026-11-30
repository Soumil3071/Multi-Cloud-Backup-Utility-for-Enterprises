package edu.cool.backup.provider;

import com.google.api.client.auth.oauth2.Credential;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.googleapis.json.GoogleJsonResponseException;
import com.google.api.client.http.FileContent;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.drive.Drive;
import edu.cool.backup.exception.ProviderSyncException;
import edu.cool.backup.util.ConfigLoader;
import edu.cool.backup.util.GoogleDriveAuthorizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Storage adapter for Google Drive using Google Drive API v3.
 * <p>
 * Key Design Principle (Section 3 & 15):
 * Uses narrow `drive.file` scope only. Stores files in a dedicated app folder
 * and uses Drive's native MD5 computation for integrity validation.
 * MERN equivalent: googleapis npm package with google.drive({ version: 'v3', auth }).
 */
public class DriveProvider implements CloudProvider {

    private static final Logger log = LoggerFactory.getLogger(DriveProvider.class);
    private static final String APPLICATION_NAME = "MultiCloud-Backup-Tool";

    private final Drive driveService;
    private volatile String targetFolderId;

    /**
     * Initializes DriveProvider using OAuth credentials from GoogleDriveAuthorizer.
     */
    public DriveProvider() throws ProviderSyncException {
        try {
            Credential credential = GoogleDriveAuthorizer.getCredentials();
            NetHttpTransport httpTransport = GoogleNetHttpTransport.newTrustedTransport();

            this.driveService = new Drive.Builder(httpTransport, GsonFactory.getDefaultInstance(), credential)
                    .setApplicationName(APPLICATION_NAME)
                    .build();

            // Check if DRIVE_FOLDER_ID is pre-configured
            String configuredFolderId = ConfigLoader.get("DRIVE_FOLDER_ID");
            if (configuredFolderId != null && !configuredFolderId.isBlank()) {
                this.targetFolderId = configuredFolderId.trim();
                log.info("Using pre-configured Google Drive folder ID: {}", this.targetFolderId);
            }

            log.info("DriveProvider successfully initialized with Google Drive API v3.");
        } catch (IOException | GeneralSecurityException e) {
            log.error("Failed to initialize Google Drive provider: {}", e.getMessage(), e);
            throw new ProviderSyncException("GOOGLE_DRIVE", "initialization", e);
        }
    }

    /**
     * Parameterized constructor for dependency injection or testing.
     */
    DriveProvider(Drive driveService, String targetFolderId) {
        this.driveService = driveService;
        this.targetFolderId = targetFolderId;
    }

    @Override
    public String name() {
        return "GOOGLE_DRIVE";
    }

    @Override
    public String upload(File local, String remoteName) throws ProviderSyncException {
        if (!local.exists() || !local.isFile()) {
            throw new ProviderSyncException(name(), "upload: local file does not exist: " + local.getAbsolutePath());
        }

        log.info("Uploading '{}' ({} bytes) to Google Drive as '{}'", local.getName(), local.length(), remoteName);

        try {
            com.google.api.services.drive.model.File fileMetadata = new com.google.api.services.drive.model.File();
            fileMetadata.setName(remoteName);

            // If a specific Drive folder ID is configured, assign it as parent
            if (targetFolderId != null && !targetFolderId.isBlank()) {
                fileMetadata.setParents(Collections.singletonList(targetFolderId.trim()));
            }

            // Probe content type or default to binary stream
            String mimeType = Files.probeContentType(local.toPath());
            if (mimeType == null || mimeType.isBlank()) {
                mimeType = "application/octet-stream";
            }

            FileContent mediaContent = new FileContent(mimeType, local);

            com.google.api.services.drive.model.File uploaded = driveService.files()
                    .create(fileMetadata, mediaContent)
                    .setFields("id, name, size, md5Checksum")
                    .execute();

            log.info("Google Drive upload succeeded. Drive File ID: '{}'", uploaded.getId());
            return uploaded.getId();
        } catch (IOException e) {
            log.error("Google Drive upload failed for '{}': {}", remoteName, e.getMessage());
            throw new ProviderSyncException(name(), "uploading file '" + remoteName + "'", e);
        }
    }

    @Override
    public void download(String remoteId, File destination) throws ProviderSyncException {
        log.info("Downloading Google Drive file ID '{}' to '{}'", remoteId, destination.getAbsolutePath());

        File parent = destination.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }

        if (destination.exists()) {
            destination.delete();
        }

        try (OutputStream out = new FileOutputStream(destination)) {
            driveService.files().get(remoteId).executeMediaAndDownloadTo(out);
            log.info("Google Drive download succeeded for file ID '{}' ({} bytes)", remoteId, destination.length());
        } catch (IOException e) {
            log.error("Google Drive download failed for file ID '{}': {}", remoteId, e.getMessage());
            throw new ProviderSyncException(name(), "downloading file ID '" + remoteId + "'", e);
        }
    }

    @Override
    public void delete(String remoteId) throws ProviderSyncException {
        log.info("Deleting Google Drive file ID '{}'", remoteId);

        try {
            driveService.files().delete(remoteId).execute();
            log.info("Google Drive delete succeeded for file ID '{}'", remoteId);
        } catch (GoogleJsonResponseException e) {
            if (e.getStatusCode() != 404) {
                throw new ProviderSyncException(name(), "deleting file ID '" + remoteId + "'", e);
            }
        } catch (IOException e) {
            log.error("Google Drive delete failed for file ID '{}': {}", remoteId, e.getMessage());
            throw new ProviderSyncException(name(), "deleting file ID '" + remoteId + "'", e);
        }
    }

    @Override
    public void deleteBackup(String storedName, String remoteId) throws ProviderSyncException {
        Set<String> ids = new LinkedHashSet<>();
        if (remoteId != null) ids.add(remoteId);
        String name = storedName.replace("\\", "\\\\").replace("'", "\\'");
        try {
            var list = driveService.files().list()
                    .setQ("name = '" + name + "' and mimeType != 'application/vnd.google-apps.folder'")
                    .setSpaces("drive")
                    .setFields("nextPageToken,incompleteSearch,files(id,name)");
            String pageToken = null;
            do {
                var page = list.setPageToken(pageToken).execute();
                if (Boolean.TRUE.equals(page.getIncompleteSearch())) {
                    throw new ProviderSyncException(name(), "listing copies for removal");
                }
                if (page.getFiles() != null) {
                    page.getFiles().stream().filter(file -> storedName.equals(file.getName()))
                            .forEach(file -> ids.add(file.getId()));
                }
                pageToken = page.getNextPageToken();
            } while (pageToken != null);
        } catch (IOException e) {
            throw new ProviderSyncException(name(), "listing copies for removal", e);
        }
        for (String id : ids) delete(id);
    }

    @Override
    public long remoteSize(String remoteId) throws ProviderSyncException {
        try {
            com.google.api.services.drive.model.File file = driveService.files().get(remoteId)
                    .setFields("size")
                    .execute();

            Long size = file.getSize();
            return (size != null) ? size : 0L;
        } catch (IOException e) {
            log.error("Google Drive remoteSize failed for file ID '{}': {}", remoteId, e.getMessage());
            throw new ProviderSyncException(name(), "fetching size for file ID '" + remoteId + "'", e);
        }
    }

    @Override
    public String remoteMd5(String remoteId) throws ProviderSyncException {
        try {
            com.google.api.services.drive.model.File file = driveService.files().get(remoteId)
                    .setFields("md5Checksum")
                    .execute();

            return file.getMd5Checksum();
        } catch (IOException e) {
            log.error("Google Drive remoteMd5 failed for file ID '{}': {}", remoteId, e.getMessage());
            throw new ProviderSyncException(name(), "fetching MD5 for file ID '" + remoteId + "'", e);
        }
    }
}

