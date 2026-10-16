package edu.cool.backup.exception;

/**
 * Base checked exception for all application-level backup and restore errors.
 * <p>
 * Why checked exception? In Java, checked exceptions force calling code to handle failures
 * explicitly (via try/catch or throws), ensuring unexpected cloud/file failures are never silently ignored.
 * MERN equivalent: Custom base Error class in Node.js.
 */
public class BackupException extends Exception {

    public BackupException(String msg) {
        super(msg);
    }

    public BackupException(String msg, Throwable cause) {
        super(msg, cause);
    }
}

