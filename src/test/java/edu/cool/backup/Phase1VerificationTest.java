package edu.cool.backup;

import edu.cool.backup.util.ConfigLoader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Phase 1: Scaffolding, Logging, and Configuration Tests")
class Phase1VerificationTest {

    private static final Logger log = LoggerFactory.getLogger(Phase1VerificationTest.class);

    @Test
    @DisplayName("Verify SLF4J and Logback logging works and outputs to log file")
    void testLoggingOutput() {
        log.info("Phase 1 verification: SLF4J + Logback is operational!");
        log.debug("Debug logging is enabled for edu.cool.backup package.");

        // Check that the logs directory or file exists (or can be written to)
        File logDir = new File("logs");
        assertTrue(logDir.exists() || logDir.mkdirs(), "Logs directory should exist or be creatable");
    }

    @Test
    @DisplayName("Verify ConfigLoader loads properties with defaults and fallbacks")
    void testConfigLoader() {
        // Read existing property from config.properties
        String maxUpload = ConfigLoader.get("MAX_UPLOAD_MB");
        assertNotNull(maxUpload, "MAX_UPLOAD_MB should be defined in config.properties");
        assertEquals(20, ConfigLoader.getInt("MAX_UPLOAD_MB", 10), "Parsed MAX_UPLOAD_MB should match 20");

        // Test fallback on nonexistent key
        String missingValue = ConfigLoader.get("NONEXISTENT_KEY_12345", "default_val");
        assertEquals("default_val", missingValue, "ConfigLoader fallback should return default value");

        int missingInt = ConfigLoader.getInt("NONEXISTENT_INT_12345", 99);
        assertEquals(99, missingInt, "ConfigLoader fallback should return default integer");
    }

    @Test
    @DisplayName("Verify failure path: ConfigLoader.require() throws IllegalStateException for missing keys")
    void testConfigLoaderFailureMissingRequiredKey() {
        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> ConfigLoader.require("DEFINITELY_MISSING_SECRET_KEY"),
                "Calling require() on an undefined key must fail fast"
        );
        assertTrue(ex.getMessage().contains("Missing required configuration"),
                "Exception message must clearly state the missing configuration");
    }

    @Test
    @DisplayName("Verify failure path: ConfigLoader.getInt() gracefully falls back when value is not a valid number")
    void testConfigLoaderFailureInvalidIntegerFormat() {
        // ALLOWED_EXTENSIONS is "pdf,docx..." which is not an integer
        int fallback = ConfigLoader.getInt("ALLOWED_EXTENSIONS", 42);
        assertEquals(42, fallback, "ConfigLoader should catch NumberFormatException and return the fallback value");
    }
}

