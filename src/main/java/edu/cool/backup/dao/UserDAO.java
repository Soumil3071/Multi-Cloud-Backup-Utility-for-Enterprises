package edu.cool.backup.dao;

import edu.cool.backup.exception.BackupException;
import edu.cool.backup.model.User;
import edu.cool.backup.util.DbConnectionManager;
import org.mindrot.jbcrypt.BCrypt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.util.Optional;

/**
 * Data Access Object for users.
 * All queries strictly use PreparedStatement to eliminate SQL injection vulnerabilities.
 * MERN equivalent: Mongoose User model queries.
 */
public class UserDAO {

    private static final Logger log = LoggerFactory.getLogger(UserDAO.class);
    private static final int BCRYPT_LOG_ROUNDS = 12;

    /**
     * Registers a new user with a hashed password.
     *
     * @param fullName      The user's display name.
     * @param email         Unique email address.
     * @param plainPassword Raw password (never persisted in plaintext).
     * @return The persisted User object with auto-generated ID.
     * @throws BackupException if validation fails or email already exists.
     * @throws SQLException    on database error.
     */
    public User register(String fullName, String email, String plainPassword) throws BackupException, SQLException {
        if (fullName == null || fullName.trim().isEmpty()) {
            throw new BackupException("Full name is required.");
        }
        if (email == null || !email.contains("@") || !email.contains(".")) {
            throw new BackupException("A valid email address is required.");
        }
        if (plainPassword == null || plainPassword.length() < 6) {
            throw new BackupException("Password must be at least 6 characters long.");
        }

        String normalizedEmail = email.trim().toLowerCase();

        if (emailExists(normalizedEmail)) {
            log.warn("Registration rejected: duplicate email '{}'", normalizedEmail);
            throw new BackupException("An account with this email address already exists.");
        }

        // Hash password with BCrypt
        String salt = BCrypt.gensalt(BCRYPT_LOG_ROUNDS);
        String passwordHash = BCrypt.hashpw(plainPassword, salt);

        String sql = "INSERT INTO users (full_name, email, password_hash) VALUES (?, ?, ?)";

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, fullName.trim());
            ps.setString(2, normalizedEmail);
            ps.setString(3, passwordHash);

            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    int generatedId = rs.getInt(1);
                    log.info("Registered new user '{}' (ID: {})", normalizedEmail, generatedId);
                    return new User(generatedId, fullName.trim(), normalizedEmail, passwordHash, new Timestamp(System.currentTimeMillis()));
                } else {
                    throw new SQLException("Failed to retrieve generated user ID.");
                }
            }
        }
    }

    /**
     * Finds a user by their email address.
     */
    public Optional<User> findByEmail(String email) throws SQLException {
        if (email == null) {
            return Optional.empty();
        }

        String sql = "SELECT user_id, full_name, email, password_hash, created_at FROM users WHERE email = ?";

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, email.trim().toLowerCase());

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    User user = new User(
                            rs.getInt("user_id"),
                            rs.getString("full_name"),
                            rs.getString("email"),
                            rs.getString("password_hash"),
                            rs.getTimestamp("created_at")
                    );
                    return Optional.of(user);
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Finds a user by their unique user_id.
     */
    public Optional<User> findById(int userId) throws SQLException {
        String sql = "SELECT user_id, full_name, email, password_hash, created_at FROM users WHERE user_id = ?";

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, userId);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    User user = new User(
                            rs.getInt("user_id"),
                            rs.getString("full_name"),
                            rs.getString("email"),
                            rs.getString("password_hash"),
                            rs.getTimestamp("created_at")
                    );
                    return Optional.of(user);
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Checks if an email is already present in the database.
     */
    public boolean emailExists(String email) throws SQLException {
        if (email == null) {
            return false;
        }

        String sql = "SELECT 1 FROM users WHERE email = ? LIMIT 1";

        try (Connection conn = DbConnectionManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, email.trim().toLowerCase());

            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /**
     * Authenticates a user using BCrypt verification.
     * Returns User if credentials match, empty otherwise.
     */
    public Optional<User> authenticate(String email, String plainPassword) throws SQLException {
        if (email == null || plainPassword == null) {
            return Optional.empty();
        }

        Optional<User> userOpt = findByEmail(email);
        if (userOpt.isEmpty()) {
            // Mitigate timing attacks by performing a dummy hash comparison
            BCrypt.checkpw(plainPassword, "$2a$12$e80yqX4j2g0wW31vQhY4XeMUpkO06Z8BZZzM5WzXbE4o7K3s6W0eq");
            return Optional.empty();
        }

        User user = userOpt.get();
        if (BCrypt.checkpw(plainPassword, user.passwordHash())) {
            log.info("Successful authentication for user: {}", user.email());
            return Optional.of(user);
        } else {
            log.warn("Authentication failed for user: {}", user.email());
            return Optional.empty();
        }
    }
}

