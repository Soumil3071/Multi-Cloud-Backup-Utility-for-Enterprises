package edu.cool.backup.provider;

import edu.cool.backup.exception.ProviderSyncException;
import edu.cool.backup.util.ConfigLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.*;

import java.io.File;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Storage adapter for Backblaze B2 using AWS SDK for Java v2 (S3-compatible API).
 * <p>
 * Backblaze B2 provides an S3-compatible REST API. By overriding the endpoint URI
 * and enabling path-style access, this adapter communicates with B2 seamlessly.
 * MERN equivalent: @aws-sdk/client-s3 with custom endpoint configuration.
 */
public class B2Provider implements CloudProvider, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(B2Provider.class);
    private static final Pattern MD5_HEX_PATTERN = Pattern.compile("^[a-fA-F0-9]{32}$");

    private final String bucketName;
    private final S3Client s3Client;

    /**
     * Initializes the B2Provider using configuration from ConfigLoader.
     */
    public B2Provider() {
        this(
                ConfigLoader.require("B2_ENDPOINT"),
                ConfigLoader.require("B2_REGION"),
                ConfigLoader.require("B2_KEY_ID"),
                ConfigLoader.require("B2_APP_KEY"),
                ConfigLoader.require("B2_BUCKET")
        );
    }

    /**
     * Parameterized constructor for custom configuration or testing.
     */
    public B2Provider(String endpoint, String region, String keyId, String appKey, String bucket) {
        this.bucketName = bucket;

        // Ensure endpoint starts with https://
        String formattedEndpoint = endpoint.trim();
        if (!formattedEndpoint.startsWith("http://") && !formattedEndpoint.startsWith("https://")) {
            formattedEndpoint = "https://" + formattedEndpoint;
        }

        log.info("Initializing B2Provider for bucket '{}' at endpoint '{}' (region '{}')",
                bucketName, formattedEndpoint, region);

        this.s3Client = S3Client.builder()
                .endpointOverride(URI.create(formattedEndpoint))
                .region(Region.of(region.trim()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(keyId.trim(), appKey.trim())
                ))
                // Backblaze B2 requires path-style access: https://s3.region.backblazeb2.com/bucket-name/key
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(true)
                        .build())
                .build();
    }

    /**
     * Package-private constructor for dependency injection (e.g., testing with mocked S3Client).
     */
    B2Provider(S3Client s3Client, String bucketName) {
        this.s3Client = s3Client;
        this.bucketName = bucketName;
    }

    @Override
    public String name() {
        return "B2";
    }

    @Override
    public String upload(File local, String remoteName) throws ProviderSyncException {
        if (!local.exists() || !local.isFile()) {
            throw new ProviderSyncException(name(), "upload: local file does not exist: " + local.getAbsolutePath());
        }

        log.info("Uploading '{}' ({} bytes) to B2 bucket '{}' as key '{}'",
                local.getName(), local.length(), bucketName, remoteName);

        try {
            PutObjectRequest putRequest = PutObjectRequest.builder()
                    .bucket(bucketName)
                    .key(remoteName)
                    .build();

            s3Client.putObject(putRequest, local.toPath());
            log.info("Upload succeeded for B2 key '{}'", remoteName);
            return remoteName;
        } catch (SdkException e) {
            log.error("B2 upload failed for file '{}' as key '{}': {}", local.getName(), remoteName, e.getMessage());
            throw new ProviderSyncException(name(), "uploading object '" + remoteName + "'", e);
        }
    }

    @Override
    public void download(String remoteId, File destination) throws ProviderSyncException {
        log.info("Downloading B2 key '{}' to '{}'", remoteId, destination.getAbsolutePath());

        // Ensure parent directories exist
        File parent = destination.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }

        // AWS SDK ResponseTransformer.toFile requires the target file not to exist already
        if (destination.exists()) {
            destination.delete();
        }

        try {
            GetObjectRequest getRequest = GetObjectRequest.builder()
                    .bucket(bucketName)
                    .key(remoteId)
                    .build();

            s3Client.getObject(getRequest, destination.toPath());
            log.info("Download succeeded for B2 key '{}' ({} bytes)", remoteId, destination.length());
        } catch (SdkException e) {
            log.error("B2 download failed for key '{}': {}", remoteId, e.getMessage());
            throw new ProviderSyncException(name(), "downloading object '" + remoteId + "'", e);
        }
    }

    @Override
    public void delete(String remoteId) throws ProviderSyncException {
        log.info("Deleting B2 key '{}' from bucket '{}'", remoteId, bucketName);

        try {
            DeleteObjectRequest deleteRequest = DeleteObjectRequest.builder()
                    .bucket(bucketName)
                    .key(remoteId)
                    .build();

            s3Client.deleteObject(deleteRequest);
            log.info("Delete succeeded for B2 key '{}'", remoteId);
        } catch (SdkException e) {
            log.error("B2 delete failed for key '{}': {}", remoteId, e.getMessage());
            throw new ProviderSyncException(name(), "deleting object '" + remoteId + "'", e);
        }
    }

    @Override
    public void deleteBackup(String storedName, String remoteId) throws ProviderSyncException {
        String key = remoteId == null ? storedName : remoteId;
        try {
            List<String> versions = new ArrayList<>();
            List<String> markers = new ArrayList<>();
            for (var page : s3Client.listObjectVersionsPaginator(
                    ListObjectVersionsRequest.builder().bucket(bucketName).prefix(key).build())) {
                page.versions().stream().filter(version -> key.equals(version.key()))
                        .map(ObjectVersion::versionId).forEach(versions::add);
                page.deleteMarkers().stream().filter(marker -> key.equals(marker.key()))
                        .map(DeleteMarkerEntry::versionId).forEach(markers::add);
            }
            Collections.reverse(versions);
            versions.addAll(markers);
            for (String versionId : versions) {
                s3Client.deleteObject(DeleteObjectRequest.builder()
                        .bucket(bucketName).key(key).versionId(versionId).build());
            }
        } catch (SdkException e) {
            throw new ProviderSyncException(name(), "removing backup versions", e);
        }
    }

    @Override
    public long remoteSize(String remoteId) throws ProviderSyncException {
        try {
            HeadObjectRequest headRequest = HeadObjectRequest.builder()
                    .bucket(bucketName)
                    .key(remoteId)
                    .build();

            HeadObjectResponse response = s3Client.headObject(headRequest);
            return response.contentLength();
        } catch (SdkException e) {
            log.error("B2 remoteSize failed for key '{}': {}", remoteId, e.getMessage());
            throw new ProviderSyncException(name(), "fetching size for '" + remoteId + "'", e);
        }
    }

    @Override
    public String remoteMd5(String remoteId) throws ProviderSyncException {
        try {
            HeadObjectRequest headRequest = HeadObjectRequest.builder()
                    .bucket(bucketName)
                    .key(remoteId)
                    .build();

            HeadObjectResponse response = s3Client.headObject(headRequest);
            String rawEtag = response.eTag();

            if (rawEtag == null || rawEtag.isBlank()) {
                return null;
            }

            // S3 and B2 wrap ETags in double quotes, e.g. "e2fc714c4727ee9395f324cd2e7f331f"
            String cleanedEtag = rawEtag.replace("\"", "").trim();

            // Section 16.1 gotcha: ETag is an MD5 only for single-part uploads (32 hex characters)
            if (MD5_HEX_PATTERN.matcher(cleanedEtag).matches()) {
                return cleanedEtag.toLowerCase();
            }

            log.debug("B2 returned non-MD5 ETag for key '{}': {}", remoteId, rawEtag);
            return null;
        } catch (SdkException e) {
            log.error("B2 remoteMd5 failed for key '{}': {}", remoteId, e.getMessage());
            throw new ProviderSyncException(name(), "fetching MD5 for '" + remoteId + "'", e);
        }
    }

    @Override
    public void close() {
        if (s3Client != null) {
            s3Client.close();
        }
    }
}
