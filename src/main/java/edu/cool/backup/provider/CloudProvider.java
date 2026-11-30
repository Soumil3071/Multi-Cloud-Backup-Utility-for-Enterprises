package edu.cool.backup.provider;

import edu.cool.backup.exception.ProviderSyncException;

import java.io.File;

/**
 * Common contract for all cloud storage adapters.
 * <p>
 * Key Design Principle (Section 5.1):
 * One interface, multiple adapters. The SyncOrchestrator and RestoreService interact
 * solely with this contract. Adding a new provider requires no modification to orchestrator logic.
 * <p>
 * MERN equivalent: Storage adapter interface / strategy pattern.
 */
public interface CloudProvider {

    /**
     * Unique identifier for this provider (e.g. "B2" or "GOOGLE_DRIVE").
     */
    String name();

    /**
     * Uploads a local file to the cloud provider.
     *
     * @param local      The local file on disk to upload.
     * @param remoteName The unique destination name to use in the cloud.
     * @return The provider-assigned remote ID (e.g., S3 object key or Google Drive file ID).
     * @throws ProviderSyncException if upload, authentication, or network fails.
     */
    String upload(File local, String remoteName) throws ProviderSyncException;

    /**
     * Downloads a file from the cloud provider to a local destination file.
     *
     * @param remoteId    The provider's remote identifier (S3 key or Drive file ID).
     * @param destination The local file where downloaded bytes will be saved.
     * @throws ProviderSyncException if download fails or file is not found.
     */
    void download(String remoteId, File destination) throws ProviderSyncException;

    /**
     * Permanently deletes a file from the cloud provider.
     *
     * @param remoteId The provider's remote identifier.
     * @throws ProviderSyncException if deletion fails.
     */
    void delete(String remoteId) throws ProviderSyncException;

    /**
     * Removes copies created under the app's unique stored name, including upload retries.
     * Providers that only support ID-based removal can use the recorded remote ID.
     */
    default void deleteBackup(String storedName, String remoteId) throws ProviderSyncException {
        if (remoteId != null) delete(remoteId);
    }

    /**
     * Retrieves the file size in bytes directly from the cloud provider metadata.
     * Used as an essential baseline integrity check.
     *
     * @param remoteId The provider's remote identifier.
     * @return Size in bytes.
     * @throws ProviderSyncException if metadata cannot be fetched.
     */
    long remoteSize(String remoteId) throws ProviderSyncException;

    /**
     * Retrieves the MD5 checksum reported by the cloud provider, or null if not supported.
     * (e.g., S3 single-part uploads return MD5 in ETag; Google Drive returns md5Checksum for binary files).
     *
     * @param remoteId The provider's remote identifier.
     * @return 32-character hex MD5 string, or null if the provider does not support/report it.
     * @throws ProviderSyncException if retrieval fails.
     */
    String remoteMd5(String remoteId) throws ProviderSyncException;
}

