package edu.cool.backup.exception;

/**
 * Thrown when data corruption is detected: calculated size or MD5 hash differs from expected value.
 */
public class ChecksumMismatchException extends BackupException {

    private final String fileName;
    private final String expected;
    private final String actual;

    public ChecksumMismatchException(String file, String expected, String actual) {
        super("Checksum mismatch for " + file + " expected=" + expected + " actual=" + actual);
        this.fileName = file;
        this.expected = expected;
        this.actual = actual;
    }

    public String getFileName() {
        return fileName;
    }

    public String getExpected() {
        return expected;
    }

    public String getActual() {
        return actual;
    }
}

