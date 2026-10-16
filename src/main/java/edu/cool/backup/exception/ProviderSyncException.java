package edu.cool.backup.exception;

/**
 * Thrown when a cloud provider encounters a network, authentication, quota, or API failure.
 */
public class ProviderSyncException extends BackupException {

    public ProviderSyncException(String provider, String what, Throwable cause) {
        super(provider + " failed during: " + what, cause);
    }

    public ProviderSyncException(String provider, String what) {
        super(provider + " failed during: " + what);
    }
}

