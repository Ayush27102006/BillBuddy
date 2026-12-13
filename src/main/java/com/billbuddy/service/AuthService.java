package com.billbuddy.service;

import com.billbuddy.dao.CategoryDAO;
import com.billbuddy.dao.UserDAO;
import com.billbuddy.dao.UserDAOImpl;
import com.billbuddy.exception.BusinessException;
import com.billbuddy.exception.NotFoundException;
import com.billbuddy.model.Category;
import com.billbuddy.model.User;
import com.billbuddy.util.DBConnection;
import com.billbuddy.util.InputValidator;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;

/**
 * Registration, login and password management.
 *
 * <p><b>Password handling.</b> Passwords are hashed with BCrypt
 * ({@link BCryptPasswordEncoder}). The original console-only database stored
 * plaintext passwords in {@code users.password}; those rows are detected through
 * the {@code LEGACY:} placeholder written by the migration and are transparently
 * re-hashed on the first successful login, so the old account keeps working.</p>
 *
 * <p><b>Why a manual encoder instead of Spring's AuthenticationManager?</b>
 * The application is a plain JDBC app, not a JPA one, so authentication is done
 * against {@link UserDAO} directly and the resulting user id is stored in the
 * HTTP session. Spring Security still supplies the BCrypt implementation and the
 * filter chain.</p>
 */
public class AuthService {

    private static final BCryptPasswordEncoder ENCODER = new BCryptPasswordEncoder(10);

    private final UserDAO userDAO = new UserDAOImpl();
    private final CategoryDAO categoryDAO = new CategoryDAO();

    /** Result of a successful login: the user plus whether the hash was upgraded. */
    public record LoginResult(User user, boolean passwordUpgraded) {
    }

    // ------------------------------------------------------------------
    // Registration
    // ------------------------------------------------------------------

    public User register(String fullName, String email, String username, String password, String phone)
            throws SQLException {
        if (!InputValidator.isValidString(fullName)) {
            throw new BusinessException("Your full name is required.");
        }
        if (!InputValidator.isValidEmail(email)) {
            throw new BusinessException("Enter a valid email address, for example name@example.com.");
        }
        if (!InputValidator.isValidUsername(username)) {
            throw new BusinessException(
                    "Username must be 3-30 characters and may contain letters, digits, dots and underscores.");
        }
        if (!InputValidator.isStrongPassword(password)) {
            throw new BusinessException(
                    "Password must be at least 8 characters and contain both letters and digits.");
        }
        if (phone != null && !phone.isBlank() && !InputValidator.isValidPhone(phone)) {
            throw new BusinessException("Enter a valid 10-digit Indian mobile number starting with 6-9.");
        }

        String cleanUsername = username.trim().toLowerCase(Locale.ROOT);
        String cleanEmail = email.trim().toLowerCase(Locale.ROOT);
        if (userDAO.usernameExists(cleanUsername, 0)) {
            throw new BusinessException("That username is already taken. Please choose another one.");
        }
        if (userDAO.emailExists(cleanEmail, 0)) {
            throw new BusinessException("An account with that email already exists. Try signing in instead.");
        }

        User user = new User(fullName.trim(), cleanEmail, cleanUsername);
        user.setPhone(phone == null || phone.isBlank() ? null : phone.trim());
        user.setPasswordHash(ENCODER.encode(password));
        user.setBusinessName(fullName.trim());
        user.setBusinessEmail(cleanEmail);
        user.setCurrency("INR");
        user.setTheme("dark");
        user.setInvoicePrefix("INV");
        user.setNotifyEmail(true);
        user.setNotifyDueDays(7);

        /*
         * Registration is atomic: the user row and the starter categories are
         * written on ONE connection inside ONE transaction. If anything fails
         * (duplicate key, constraint, seeding error) the rollback removes the
         * half-created account, so a retry never collides with an orphan row.
         *
         * The pre-checks above give friendly messages in the normal case; the
         * 1062 handler below covers the race where another request registers
         * the same username/email between the check and the insert.
         */
        try (Connection conn = DBConnection.getConnection()) {
            boolean previousAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                int userId = userDAO.insert(conn, user);
                user.setUserId(userId);
                seedDefaultCategories(conn, userId);
                conn.commit();
            } catch (SQLException e) {
                rollbackQuietly(conn);
                if (e.getErrorCode() == 1062) {   // MySQL duplicate key
                    throw duplicateAccount(e);
                }
                throw e;
            } catch (RuntimeException e) {
                rollbackQuietly(conn);
                throw e;
            } finally {
                try {
                    conn.setAutoCommit(previousAutoCommit);
                } catch (SQLException ignored) {
                    // The pool resets the connection on return anyway.
                }
            }
        }
        return user;
    }

    /** Maps a MySQL duplicate-key error to a field-specific registration message. */
    private BusinessException duplicateAccount(SQLException e) {
        String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
        if (message.contains("email")) {
            return new BusinessException(
                    "An account with that email already exists. Try signing in instead.");
        }
        if (message.contains("username")) {
            return new BusinessException(
                    "That username is already taken. Please choose another one.");
        }
        return new BusinessException(
                "That username or email is already registered. Try signing in instead.");
    }

    private void rollbackQuietly(Connection conn) {
        try {
            conn.rollback();
        } catch (SQLException ignored) {
            // Preserve the original failure; the pool discards a broken connection.
        }
    }

    /**
     * Every new account gets a small, sensible starter set of categories so the
     * income/expense forms are usable immediately. This runs once, inside the
     * registration transaction only — it never seeds data for an existing
     * account, and a failure rolls the whole account creation back.
     */
    private void seedDefaultCategories(Connection conn, int userId) throws SQLException {
        String[][] expense = {
                {"Food & Dining", "#F87171", "utensils"},
                {"Rent", "#F59E0B", "home"},
                {"Transport", "#38BDF8", "car"},
                {"Shopping", "#A78BFA", "shopping-bag"},
                {"Utilities", "#22C55E", "zap"},
                {"Health", "#FB7185", "heart-pulse"},
                {"Entertainment", "#7C5CFC", "clapperboard"},
                {"Other", "#94A3B8", "circle-ellipsis"}
        };
        String[][] income = {
                {"Salary", "#22C55E", "wallet"},
                {"Freelance", "#A78BFA", "laptop"},
                {"Investments", "#38BDF8", "trending-up"},
                {"Other Income", "#94A3B8", "circle-plus"}
        };
        for (String[] row : expense) {
            Category category = new Category(row[0], "EXPENSE");
            category.setColor(row[1]);
            category.setIcon(row[2]);
            categoryDAO.addCategory(conn, userId, category);
        }
        for (String[] row : income) {
            Category category = new Category(row[0], "INCOME");
            category.setColor(row[1]);
            category.setIcon(row[2]);
            categoryDAO.addCategory(conn, userId, category);
        }
    }

    // ------------------------------------------------------------------
    // Login
    // ------------------------------------------------------------------

    public LoginResult login(String identifier, String rawPassword) throws SQLException {
        if (!InputValidator.isValidString(identifier) || !InputValidator.isValidString(rawPassword)) {
            throw new BusinessException("Enter your username/email and password.");
        }
        User user = userDAO.findByUsernameOrEmail(identifier.trim())
                .orElseThrow(() -> new BusinessException("Incorrect username/email or password."));

        String stored = user.getPasswordHash();
        boolean upgraded = false;

        if (stored != null && stored.startsWith("LEGACY:")) {
            // Original console database: plaintext password in users.password.
            String legacyPassword = stored.substring("LEGACY:".length());
            if (!legacyPassword.equals(rawPassword)) {
                throw new BusinessException("Incorrect username/email or password.");
            }
            String newHash = ENCODER.encode(rawPassword);
            userDAO.updatePassword(user.getUserId(), newHash);
            userDAO.replaceLegacyPassword(user.getUserId(), newHash);
            user.setPasswordHash(newHash);
            upgraded = true;
        } else if (stored == null || stored.isBlank()) {
            throw new BusinessException(
                    "This account has no password set. Run the v2 migration or register a new account.");
        } else if (!ENCODER.matches(rawPassword, stored)) {
            throw new BusinessException("Incorrect username/email or password.");
        }

        userDAO.touchLastLogin(user.getUserId());
        return new LoginResult(user, upgraded);
    }

    // ------------------------------------------------------------------
    // Password change
    // ------------------------------------------------------------------

    public void changePassword(int userId, String currentPassword, String newPassword, String confirmPassword)
            throws SQLException {
        if (!InputValidator.isStrongPassword(newPassword)) {
            throw new BusinessException(
                    "The new password must be at least 8 characters and contain both letters and digits.");
        }
        if (!newPassword.equals(confirmPassword)) {
            throw new BusinessException("The new password and confirmation do not match.");
        }
        User user = userDAO.findById(userId)
                .orElseThrow(() -> new NotFoundException("That account no longer exists."));

        String stored = user.getPasswordHash();
        boolean currentOk;
        if (stored != null && stored.startsWith("LEGACY:")) {
            currentOk = stored.substring("LEGACY:".length()).equals(currentPassword);
        } else {
            currentOk = stored != null && ENCODER.matches(currentPassword, stored);
        }
        if (!currentOk) {
            throw new BusinessException("Your current password is incorrect.");
        }
        if (currentPassword.equals(newPassword)) {
            throw new BusinessException("Choose a password different from your current one.");
        }

        String newHash = ENCODER.encode(newPassword);
        userDAO.updatePassword(userId, newHash);
        userDAO.replaceLegacyPassword(userId, newHash);
    }

    /** Used by the unit tests and by a "forgot password" admin path. */
    public static String hash(String rawPassword) {
        return ENCODER.encode(rawPassword);
    }

    public static boolean matches(String rawPassword, String hash) {
        if (hash == null) {
            return false;
        }
        if (hash.startsWith("LEGACY:")) {
            return hash.substring("LEGACY:".length()).equals(rawPassword);
        }
        return ENCODER.matches(rawPassword, hash);
    }
}
