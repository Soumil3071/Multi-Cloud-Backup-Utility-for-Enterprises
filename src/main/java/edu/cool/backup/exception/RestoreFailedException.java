package edu.cool.backup.exception;

/**
 * Thrown when disaster recovery fails because all available cloud providers failed or returned corrupted bytes.
 */
public class RestoreFailedException extends BackupException {

    private final String fileName;

    public RestoreFailedException(String file) {
        super("Could not restore " + file + " from any provider");
        this.fileName = file;
    }

    public RestoreFailedException(String file, Throwable cause) {
        super("Could not restore " + file + " from any provider", cause);
        this.fileName = file;
    }

    public String getFileName() {
        return fileName;
    }
}

