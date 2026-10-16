package edu.cool.backup.service;

import edu.cool.backup.exception.BackupException;
import edu.cool.backup.exception.DisallowedFileTypeException;
import edu.cool.backup.exception.FileTooLargeException;
import edu.cool.backup.util.ConfigLoader;

import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Validates file sizes, allowed file extensions, and sanitizes filenames.
 * Section 9.2 reference implementation.
 */
public class FileValidator {

    private final long maxBytes;
    private final Set<String> allowedExtensions;

    /**
     * Initializes validator using values configured in ConfigLoader.
     */
    public FileValidator() {
        int maxMb = ConfigLoader.getInt("MAX_UPLOAD_MB", 20);
        this.maxBytes = (long) maxMb * 1024L * 1024L;

        String extensions = ConfigLoader.get("ALLOWED_EXTENSIONS", "pdf,docx,png,jpg,txt,zip,csv");
        this.allowedExtensions = Arrays.stream(extensions.split(","))
                .map(String::trim)
                .map(String::toLowerCase)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }

    /**
     * Explicit parameterized constructor for custom limits or unit tests.
     */
    public FileValidator(long maxBytes, Set<String> allowedExtensions) {
        this.maxBytes = maxBytes;
        this.allowedExtensions = new HashSet<>(allowedExtensions);
    }

    /**
     * Validates that the file size is within limits and its extension is on the allow-list.
     */
    public void validate(String fileName, long size) throws BackupException {
        if (fileName == null || fileName.isBlank()) {
            throw new BackupException("File name cannot be empty.");
        }

        if (size <= 0) {
            throw new BackupException("Uploaded file cannot be empty (0 bytes).");
        }

        if (size > maxBytes) {
            throw new FileTooLargeException(fileName, size, maxBytes);
        }

        int dot = fileName.lastIndexOf('.');
        String ext = (dot < 0) ? "" : fileName.substring(dot + 1).toLowerCase();

        if (!allowedExtensions.contains(ext)) {
            throw new DisallowedFileTypeException(fileName, ext);
        }
    }

    /**
     * Strips any path information the browser sends to prevent directory traversal attacks.
     * Example: "../../malicious.exe" becomes "malicious.exe".
     */
    public static String safeName(String submitted) {
        if (submitted == null || submitted.isBlank()) {
            return "unnamed_file";
        }
        return Paths.get(submitted).getFileName().toString();
    }

    public long getMaxBytes() {
        return maxBytes;
    }

    public Set<String> getAllowedExtensions() {
        return allowedExtensions;
    }
}

