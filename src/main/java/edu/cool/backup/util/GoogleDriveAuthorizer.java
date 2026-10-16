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
        String secretPath = ConfigLoader.get("GOOGLE_CLIENT_SECRET_PATH", "client_secret.json");
        String tokensDirPath = ConfigLoader.get("GOOGLE_TOKENS_DIR", "tokens");

        File secretFile = new File(secretPath);
        if (!secretFile.exists()) {
            throw new IOException("Google client secret file not found: " + secretFile.getAbsolutePath());
        }

        File tokensDir = new File(tokensDirPath);
        if (!tokensDir.exists()) {
            tokensDir.mkdirs();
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

        // Check if an existing stored credential already exists
        Credential credential = flow.loadCredential("user");
        if (credential != null && credential.getRefreshToken() != null) {
            log.info("Reusing existing Google Drive authorized refresh token from '{}'", tokensDir.getAbsolutePath());
            return credential;
        }

        log.info("No stored credential found in '{}'. Launching local browser for one-time consent...", tokensDir.getAbsolutePath());

        // Launch local receiver on a free port to capture the authorization callback
        LocalServerReceiver receiver = new LocalServerReceiver.Builder().setPort(8888).build();
        return new AuthorizationCodeInstalledApp(flow, receiver).authorize("user");
    }

    /**
     * Standalone main method so the developer can run one-off authorization from the terminal.
     */
    public static void main(String[] args) {
        try {
            log.info("Starting Google Drive one-time authorization...");
            getCredentials();
            log.info("Google Drive authorization SUCCESS! Refresh token stored successfully.");
            System.out.println("Google Drive authorization successful!");
        } catch (Exception e) {
            log.error("Google Drive authorization failed: {}", e.getMessage(), e);
            System.err.println("Authorization error: " + e.getMessage());
            System.exit(1);
        }
    }
}

