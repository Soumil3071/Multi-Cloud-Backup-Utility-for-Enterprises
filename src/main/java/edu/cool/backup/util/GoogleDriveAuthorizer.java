package edu.cool.backup.util;

import com.google.api.client.auth.oauth2.Credential;
import com.google.api.client.extensions.java6.auth.oauth2.AuthorizationCodeInstalledApp;
import com.google.api.client.extensions.jetty.auth.oauth2.LocalServerReceiver;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.client.util.store.FileDataStoreFactory;
import com.google.api.services.drive.DriveScopes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Collections;
import java.util.List;

/**
 * Handles OAuth 2.0 authorization for Google Drive API.
 * Uses narrow DriveScopes.DRIVE_FILE scope as specified in Section 3 & 15.
 * Saves tokens in GOOGLE_TOKENS_DIR so web app and background threads reuse them.
 */
public final class GoogleDriveAuthorizer {

    private static final Logger log = LoggerFactory.getLogger(GoogleDriveAuthorizer.class);
    private static final GsonFactory JSON_FACTORY = GsonFactory.getDefaultInstance();

    // Narrow drive.file scope: allows access only to files created or opened by this app
    private static final List<String> SCOPES = Collections.singletonList(DriveScopes.DRIVE_FILE);

    private GoogleDriveAuthorizer() {
        // Prevent instantiation
    }

    /**
     * Authorizes and returns the stored or newly acquired Credential.
     */
    public static Credential getCredentials() throws IOException, GeneralSecurityException {
        return getCredentials(false);
    }

    /**
     * Walks up from the working directory (Tomcat/Cargo does not start in the project root)
     * to find a relative path; absolute paths are returned unchanged.
     */
    private static File resolve(String path) {
        File f = new File(path);
        if (f.isAbsolute() || f.exists()) {
            return f.getAbsoluteFile();
        }
        File dir = new File("").getAbsoluteFile();
        while (dir != null) {
            File candidate = new File(dir, path);
            if (candidate.exists()) {
                return candidate;
            }
            dir = dir.getParentFile();
        }
        return f.getAbsoluteFile();
    }

    private static Credential getCredentials(boolean interactive) throws IOException, GeneralSecurityException {
        String secretPath = ConfigLoader.get("GOOGLE_CLIENT_SECRET_PATH", "client_secret.json");
        String tokensDirPath = ConfigLoader.get("GOOGLE_TOKENS_DIR", "tokens");

        File secretFile = resolve(secretPath);
        if (!secretFile.exists()) {
            throw new IOException("Google client secret file not found: " + secretFile.getAbsolutePath());
        }

        File tokensDir = resolve(tokensDirPath);
        if (!tokensDir.exists()) {
            tokensDir.mkdirs();
        }

        // When running interactively (e.g. initial setup or re-authorization),
        // remove existing token so Google OAuth consent screen actually prompts in the browser
        if (interactive) {
            File existingToken = new File(tokensDir, "StoredCredential");
            if (existingToken.exists()) {
                log.info("Interactive authorization requested: removing existing '{}' to force re-authorization.", existingToken.getAbsolutePath());
                existingToken.delete();
            }
        }

        NetHttpTransport httpTransport = GoogleNetHttpTransport.newTrustedTransport();

        GoogleClientSecrets clientSecrets;
        try (InputStreamReader reader = new InputStreamReader(new FileInputStream(secretFile), StandardCharsets.UTF_8)) {
            clientSecrets = GoogleClientSecrets.load(JSON_FACTORY, reader);
        }

        GoogleAuthorizationCodeFlow flow = new GoogleAuthorizationCodeFlow.Builder(
                httpTransport,
                JSON_FACTORY,
                clientSecrets,
                SCOPES
        )
                .setDataStoreFactory(new FileDataStoreFactory(tokensDir))
                .setAccessType("offline") // ensures a refresh token is returned
                .build();

        // Check if an existing stored credential already exists (non-interactive mode)
        if (!interactive) {
            Credential credential = flow.loadCredential("user");
            if (credential != null && credential.getRefreshToken() != null) {
                log.info("Reusing existing Google Drive authorized refresh token from '{}'", tokensDir.getAbsolutePath());
                return credential;
            }
            throw new IOException("No stored Google Drive token in '" + tokensDir.getAbsolutePath()
                    + "'. Run GoogleDriveAuthorizer.main() or reauthorize-drive.bat to authorize.");
        }

        log.info("Launching local browser on port 8888 for Google Drive OAuth consent...");
        System.out.println("Opening browser for Google Drive authorization...");
        System.out.println("If browser does not open automatically, visit the URL shown above.");

        // Launch local receiver on a free port to capture the authorization callback
        LocalServerReceiver receiver = new LocalServerReceiver.Builder().setPort(8888).build();
        return new AuthorizationCodeInstalledApp(flow, receiver).authorize("user");
    }

    /**
     * Standalone main method so the developer can run one-off authorization from the terminal.
     */
    public static void main(String[] args) {
        try {
            log.info("Starting Google Drive authorization / re-authorization utility...");
            System.out.println("=================================================");
            System.out.println("   Google Drive OAuth Re-authorization Utility   ");
            System.out.println("=================================================");
            getCredentials(true);
            log.info("Google Drive authorization SUCCESS! Refresh token stored successfully.");
            System.out.println("\nSUCCESS: Google Drive authorization completed!");
            System.out.println("New tokens saved to tokens/StoredCredential.");
        } catch (Exception e) {
            log.error("Google Drive authorization failed: {}", e.getMessage(), e);
            System.err.println("\nERROR: Google Drive authorization failed: " + e.getMessage());
            System.exit(1);
        }
    }
}

