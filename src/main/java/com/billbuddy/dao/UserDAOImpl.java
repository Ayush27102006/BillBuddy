package com.billbuddy.dao;

import com.billbuddy.model.User;
import com.billbuddy.util.DBConnection;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.Optional;

/**
 * JDBC implementation of {@link UserDAO}.
 *
 * <p>Uses readable column sets resolved at runtime so the class keeps working on
 * a database that has not yet been migrated (the legacy schema has no
 * {@code username} or business-profile columns).</p>
 */
public class UserDAOImpl implements UserDAO {

    @Override
    public Optional<User> findByUsernameOrEmail(String identifier) throws SQLException {
        String sql = "SELECT u.* FROM users u WHERE LOWER(u.username) = LOWER(?) OR LOWER(u.email) = LOWER(?) LIMIT 1";
        DBConnection.log(sql);
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, identifier);
            ps.setString(2, identifier);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<User> findById(int userId) throws SQLException {
        String sql = "SELECT u.* FROM users u WHERE u.user_id = ?";
        DBConnection.log(sql);
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<User> findByEmail(String email) throws SQLException {
        String sql = "SELECT u.* FROM users u WHERE LOWER(u.email) = LOWER(?) LIMIT 1";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public boolean usernameExists(String username, int excludeUserId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM users WHERE LOWER(username) = LOWER(?) AND user_id <> ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            ps.setInt(2, excludeUserId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    @Override
    public boolean emailExists(String email, int excludeUserId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM users WHERE LOWER(email) = LOWER(?) AND user_id <> ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, email);
            ps.setInt(2, excludeUserId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    @Override
    public int insert(User user) throws SQLException {
        try (Connection conn = DBConnection.getConnection()) {
            return insert(conn, user);
        }
    }

    @Override
    public int insert(Connection conn, User user) throws SQLException {
        // `password` is the original console-only NOT NULL column and has no
        // default. The website authenticates against `password_hash`, but the
        // insert must still supply `password` or MySQL 8 strict mode rejects
        // the row with "Field 'password' doesn't have a default value".
        // Both columns receive the BCrypt hash: no plaintext is ever stored.
        String sql = """
                INSERT INTO users
                    (username, password, password_hash, full_name, email, phone, address,
                     business_name, business_address, business_phone, business_email,
                     gst_number, currency, theme, invoice_prefix, invoice_notes,
                     notify_email, notify_due_days)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        DBConnection.log(sql);
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, user.getUsername());
            ps.setString(2, user.getPasswordHash());
            ps.setString(3, user.getPasswordHash());
            ps.setString(4, user.getName());
            ps.setString(5, user.getEmail());
            ps.setString(6, user.getPhone());
            ps.setString(7, user.getAddress());
            ps.setString(8, user.getBusinessName());
            ps.setString(9, user.getBusinessAddress());
            ps.setString(10, user.getBusinessPhone());
            ps.setString(11, user.getBusinessEmail());
            ps.setString(12, user.getGstNumber());
            ps.setString(13, user.getCurrency());
            ps.setString(14, user.getTheme());
            ps.setString(15, user.getInvoicePrefix());
            ps.setString(16, user.getInvoiceNotes());
            ps.setBoolean(17, user.isNotifyEmail());
            ps.setInt(18, user.getNotifyDueDays());
            if (ps.executeUpdate() == 0) {
                throw new SQLException("Creating user failed, no rows affected.");
            }
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
            throw new SQLException("Creating user failed, no id obtained.");
        }
    }

    @Override
    public boolean updateProfile(User user) throws SQLException {
        String sql = """
                UPDATE users SET full_name = ?, email = ?, phone = ?, address = ?,
                    business_name = ?, business_address = ?, business_phone = ?,
                    business_email = ?, gst_number = ?
                WHERE user_id = ?
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, user.getName());
            ps.setString(2, user.getEmail());
            ps.setString(3, user.getPhone());
            ps.setString(4, user.getAddress());
            ps.setString(5, user.getBusinessName());
            ps.setString(6, user.getBusinessAddress());
            ps.setString(7, user.getBusinessPhone());
            ps.setString(8, user.getBusinessEmail());
            ps.setString(9, user.getGstNumber());
            ps.setInt(10, user.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    @Override
    public boolean updatePassword(int userId, String passwordHash) throws SQLException {
        String sql = "UPDATE users SET password_hash = ? WHERE user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, passwordHash);
            ps.setInt(2, userId);
            return ps.executeUpdate() > 0;
        }
    }

    @Override
    public boolean updateSettings(User user) throws SQLException {
        String sql = """
                UPDATE users SET currency = ?, theme = ?, invoice_prefix = ?,
                    invoice_notes = ?, notify_email = ?, notify_due_days = ?
                WHERE user_id = ?
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, user.getCurrency());
            ps.setString(2, user.getTheme());
            ps.setString(3, user.getInvoicePrefix());
            ps.setString(4, user.getInvoiceNotes());
            ps.setBoolean(5, user.isNotifyEmail());
            ps.setInt(6, user.getNotifyDueDays());
            ps.setInt(7, user.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    @Override
    public void touchLastLogin(int userId) throws SQLException {
        String sql = "UPDATE users SET last_login_at = CURRENT_TIMESTAMP WHERE user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.executeUpdate();
        }
    }

    @Override
    public Optional<String> findLegacyPlaintextPassword(int userId) throws SQLException {
        if (!columnExists("password")) {
            return Optional.empty();
        }
        String sql = "SELECT password FROM users WHERE user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.ofNullable(rs.getString(1));
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public boolean replaceLegacyPassword(int userId, String bcryptHash) throws SQLException {
        if (!columnExists("password")) {
            return false;
        }
        String sql = "UPDATE users SET password = ? WHERE user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, bcryptHash);
            ps.setInt(2, userId);
            return ps.executeUpdate() > 0;
        }
    }

    /** Cached column-existence check so the legacy lookup stays cheap. */
    private Boolean legacyPasswordColumn;

    private boolean columnExists(String column) throws SQLException {
        if (legacyPasswordColumn != null) {
            return legacyPasswordColumn;
        }
        String sql = """
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name = 'users' AND column_name = ?
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, column);
            try (ResultSet rs = ps.executeQuery()) {
                legacyPasswordColumn = rs.next() && rs.getInt(1) > 0;
            }
        }
        return legacyPasswordColumn;
    }

    private User mapRow(ResultSet rs) throws SQLException {
        User user = new User();
        user.setUserId(rs.getInt("user_id"));
        user.setUsername(getStringOrNull(rs, "username"));
        user.setPasswordHash(getStringOrNull(rs, "password_hash"));
        user.setName(getStringOrNull(rs, "full_name"));
        user.setEmail(getStringOrNull(rs, "email"));
        user.setPhone(getStringOrNull(rs, "phone"));
        user.setAddress(getStringOrNull(rs, "address"));
        user.setBusinessName(getStringOrNull(rs, "business_name"));
        user.setBusinessAddress(getStringOrNull(rs, "business_address"));
        user.setBusinessPhone(getStringOrNull(rs, "business_phone"));
        user.setBusinessEmail(getStringOrNull(rs, "business_email"));
        user.setGstNumber(getStringOrNull(rs, "gst_number"));
        String currency = getStringOrNull(rs, "currency");
        user.setCurrency(currency == null ? "INR" : currency);
        String theme = getStringOrNull(rs, "theme");
        user.setTheme(theme == null ? "dark" : theme);
        String prefix = getStringOrNull(rs, "invoice_prefix");
        user.setInvoicePrefix(prefix == null ? "INV" : prefix);
        user.setInvoiceNotes(getStringOrNull(rs, "invoice_notes"));
        try {
            user.setNotifyEmail(rs.getBoolean("notify_email"));
            user.setNotifyDueDays(rs.getInt("notify_due_days"));
        } catch (SQLException ignored) {
            // pre-migration database
        }
        Timestamp created = getTimestampOrNull(rs, "created_at");
        user.setCreatedAt(created == null ? null : created.toLocalDateTime());
        Timestamp updated = getTimestampOrNull(rs, "updated_at");
        user.setUpdatedAt(updated == null ? null : updated.toLocalDateTime());
        Timestamp lastLogin = getTimestampOrNull(rs, "last_login_at");
        user.setLastLoginAt(lastLogin == null ? null : lastLogin.toLocalDateTime());
        return user;
    }

    /** Reads a column if it exists, otherwise returns null (pre-migration safety). */
    private String getStringOrNull(ResultSet rs, String column) {
        try {
            return rs.getString(column);
        } catch (SQLException e) {
            return null;
        }
    }

    private Timestamp getTimestampOrNull(ResultSet rs, String column) {
        try {
            return rs.getTimestamp(column);
        } catch (SQLException e) {
            return null;
        }
    }
}
