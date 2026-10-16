package edu.cool.backup.exception;

/**
 * Thrown when an uploaded file exceeds the configured maximum size in bytes.
 */
public class FileTooLargeException extends BackupException {

    private final String fileName;
    private final long sizeBytes;
    private final long maxBytes;

    public FileTooLargeException(String file, long size, long max) {
        super(file + " is " + size + " bytes; the limit is " + max + " bytes");
        this.fileName = file;
        this.sizeBytes = size;
        this.maxBytes = max;
    }

    public String getFileName() {
        return fileName;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public long getMaxBytes() {
        return maxBytes;
    }
}

