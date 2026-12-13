package com.billbuddy.dao;

import com.billbuddy.model.User;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;

/**
 * All SQL for the {@code users} table.
 *
 * <p>Only JDBC + {@link java.sql.PreparedStatement}. No ORM.</p>
 */
public interface UserDAO {

    /** Finds a user by username or email (login). */
    Optional<User> findByUsernameOrEmail(String identifier) throws SQLException;

    Optional<User> findById(int userId) throws SQLException;

    Optional<User> findByEmail(String email) throws SQLException;

    boolean usernameExists(String username, int excludeUserId) throws SQLException;

    boolean emailExists(String email, int excludeUserId) throws SQLException;

    /** Inserts a new user and returns the generated id. */
    int insert(User user) throws SQLException;

    /**
     * Inserts a new user on a caller-supplied connection so registration can
     * insert the user and its default categories in one transaction.
     * The caller owns the connection and the commit/rollback.
     */
    int insert(Connection conn, User user) throws SQLException;

    boolean updateProfile(User user) throws SQLException;

    boolean updatePassword(int userId, String passwordHash) throws SQLException;

    boolean updateSettings(User user) throws SQLException;

    void touchLastLogin(int userId) throws SQLException;

    /** Plaintext->BCrypt migration helper: reads the legacy column if it exists. */
    Optional<String> findLegacyPlaintextPassword(int userId) throws SQLException;

    boolean replaceLegacyPassword(int userId, String bcryptHash) throws SQLException;
}
