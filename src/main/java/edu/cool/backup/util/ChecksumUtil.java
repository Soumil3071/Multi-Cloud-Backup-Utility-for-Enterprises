package edu.cool.backup.util;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Utility for computing MD5 checksums of files and streams.
 * MERN equivalent: crypto.createHash('md5').update(buffer).digest('hex')
 */
public final class ChecksumUtil {

    private ChecksumUtil() {
        // Prevent instantiation
    }

    /**
     * Computes the 32-character lowercase hexadecimal MD5 hash of a local file.
     * Uses buffered streaming to ensure low memory footprint even for larger files.
     */
    public static String md5Hex(File file) throws IOException {
        if (!file.exists() || !file.isFile()) {
            throw new IOException("File does not exist or is not a regular file: " + file.getAbsolutePath());
        }

        try (InputStream in = new FileInputStream(file)) {
            return md5Hex(in);
        }
    }

    /**
     * Computes the MD5 hex string from an input stream.
     */
    public static String md5Hex(InputStream in) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
            byte[] hashBytes = digest.digest();
            return bytesToHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 algorithm is not available in JVM", e);
        }
    }

    /**
     * Converts raw bytes to lowercase hexadecimal string.
     */
    public static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}

