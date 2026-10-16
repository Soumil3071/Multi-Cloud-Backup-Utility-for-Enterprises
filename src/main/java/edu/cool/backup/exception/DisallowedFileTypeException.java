package edu.cool.backup.exception;

/**
 * Thrown when an uploaded file's extension is not on the configured allow-list.
 */
public class DisallowedFileTypeException extends BackupException {

    private final String fileName;
    private final String extension;

    public DisallowedFileTypeException(String file, String ext) {
        super("Files of type ." + ext + " are not allowed: " + file);
        this.fileName = file;
        this.extension = ext;
    }

    public String getFileName() {
        return fileName;
    }

    public String getExtension() {
        return extension;
    }
}

