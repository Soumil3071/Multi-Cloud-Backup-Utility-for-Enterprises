package edu.cool.backup.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Configuration loader reading environment variables first, falling back to config.properties.
 * In MERN terms: this is equivalent to reading process.env first, and dotenv / config object second.
 */
public final class ConfigLoader {

    private static final Logger log = LoggerFactory.getLogger(ConfigLoader.class);
    private static final Properties FILE = new Properties();

    static {
        try (InputStream in = ConfigLoader.class.getClassLoader().getResourceAsStream("config.properties")) {
            if (in != null) {
                FILE.load(in);
                log.info("Loaded configuration properties from classpath: config.properties");
            } else {
                log.warn("config.properties not found on classpath; relying solely on environment variables.");
            }
        } catch (IOException e) {
            log.warn("Could not read config.properties, falling back to environment variables: {}", e.getMessage());
        }
    }

    private ConfigLoader() {
        // Prevent instantiation of utility class
    }

    /**
     * Retrieves a configuration value by key.
     * System environment variable takes precedence over config.properties.
     */
    public static String get(String key) {
        String env = System.getenv(key);
        if (env != null && !env.isBlank()) {
            return env.trim();
        }
        String prop = FILE.getProperty(key);
        return (prop != null && !prop.isBlank()) ? prop.trim() : null;
    }

    /**
     * Retrieves a configuration value by key or returns a fallback value if absent.
     */
    public static String get(String key, String fallback) {
        String value = get(key);
        return (value != null) ? value : fallback;
    }

    /**
     * Retrieves a configuration value by key or throws IllegalStateException if absent.
     */
    public static String require(String key) {
        String v = get(key);
        if (v == null || v.isBlank()) {
            throw new IllegalStateException("Missing required configuration: " + key);
        }
        return v;
    }

    /**
     * Retrieves an integer configuration property with a fallback default.
     */
    public static int getInt(String key, int fallback) {
        String v = get(key);
        if (v == null || v.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(v.trim());
        } catch (NumberFormatException e) {
            log.warn("Invalid integer for config key '{}' ('{}'), using fallback: {}", key, v, fallback);
            return fallback;
        }
    }

    /**
     * Retrieves a long configuration property with a fallback default.
     */
    public static long getLong(String key, long fallback) {
        String v = get(key);
        if (v == null || v.isBlank()) {
            return fallback;
        }
        try {
            return Long.parseLong(v.trim());
        } catch (NumberFormatException e) {
            log.warn("Invalid long for config key '{}' ('{}'), using fallback: {}", key, v, fallback);
            return fallback;
        }
    }
}

