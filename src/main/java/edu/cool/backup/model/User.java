package edu.cool.backup.model;

import java.io.Serializable;
import java.sql.Timestamp;

/**
 * Model representing a registered user.
 * Stored in session as the authentication token.
 * MERN equivalent: User schema / session user object.
 */
public record User(
        int userId,
        String fullName,
        String email,
        String passwordHash,
        Timestamp createdAt
) implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * Factory constructor for creating a user before database insertion (ID = 0).
     */
    public static User createNew(String fullName, String email, String passwordHash) {
        return new User(0, fullName, email, passwordHash, new Timestamp(System.currentTimeMillis()));
    }
}

