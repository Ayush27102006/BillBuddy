package com.billbuddy.service;

import com.billbuddy.dao.UserDAO;
import com.billbuddy.dao.UserDAOImpl;
import com.billbuddy.exception.BusinessException;
import com.billbuddy.exception.NotFoundException;
import com.billbuddy.model.User;
import com.billbuddy.util.InputValidator;

import java.sql.SQLException;
import java.util.Set;

/**
 * Profile and preference persistence.
 *
 * <p>Every method takes the user id explicitly rather than reading a thread
 * local: profile edits are about the signed-in account, and being explicit keeps
 * the controller honest about which row it is changing.</p>
 */
public class UserService {

    private static final Set<String> ALLOWED_THEMES = Set.of("dark", "light", "system");
    private static final Set<String> ALLOWED_CURRENCIES = Set.of("INR");

    private final UserDAO userDAO = new UserDAOImpl();

    public User getById(int userId) throws SQLException {
        return userDAO.findById(userId)
                .orElseThrow(() -> new NotFoundException("That account no longer exists."));
    }

    public User updateProfile(int userId, String fullName, String email, String phone,
                              String address, String businessName, String businessAddress,
                              String businessPhone, String businessEmail, String gstNumber)
            throws SQLException {
        User user = getById(userId);
        if (!InputValidator.isValidString(fullName)) {
            throw new BusinessException("Your full name is required.");
        }
        if (!InputValidator.isValidEmail(email)) {
            throw new BusinessException("Enter a valid email address.");
        }
        if (phone != null && !phone.isBlank() && !InputValidator.isValidPhone(phone)) {
            throw new BusinessException("Enter a valid 10-digit Indian mobile number starting with 6-9.");
        }
        if (businessPhone != null && !businessPhone.isBlank() && !InputValidator.isValidPhone(businessPhone)) {
            throw new BusinessException("Enter a valid business phone number.");
        }
        if (businessEmail != null && !businessEmail.isBlank() && !InputValidator.isValidEmail(businessEmail)) {
            throw new BusinessException("Enter a valid business email address.");
        }
        if (gstNumber != null && !gstNumber.isBlank() && !gstNumber.trim().matches("[0-9A-Za-z]{15}")) {
            throw new BusinessException("A GSTIN must be exactly 15 characters.");
        }
        if (userDAO.emailExists(email.trim(), userId)) {
            throw new BusinessException("Another account already uses that email address.");
        }

        user.setName(fullName.trim());
        user.setEmail(email.trim().toLowerCase());
        user.setPhone(blankToNull(phone));
        user.setAddress(blankToNull(address));
        user.setBusinessName(blankToNull(businessName));
        user.setBusinessAddress(blankToNull(businessAddress));
        user.setBusinessPhone(blankToNull(businessPhone));
        user.setBusinessEmail(blankToNull(businessEmail));
        user.setGstNumber(blankToNull(gstNumber) == null ? null : gstNumber.trim().toUpperCase());
        userDAO.updateProfile(user);
        return getById(userId);
    }

    public User updateSettings(int userId, String currency, String theme, String invoicePrefix,
                               String invoiceNotes, boolean notifyEmail, int notifyDueDays)
            throws SQLException {
        User user = getById(userId);
        String cleanCurrency = currency == null ? "INR" : currency.trim().toUpperCase();
        if (!ALLOWED_CURRENCIES.contains(cleanCurrency)) {
            throw new BusinessException("Only INR is supported at the moment.");
        }
        String cleanTheme = theme == null ? "dark" : theme.trim().toLowerCase();
        if (!ALLOWED_THEMES.contains(cleanTheme)) {
            throw new BusinessException("Theme must be dark, light or system.");
        }
        String prefix = invoicePrefix == null || invoicePrefix.isBlank() ? "INV" : invoicePrefix.trim().toUpperCase();
        if (!prefix.matches("[A-Z0-9]{2,5}")) {
            throw new BusinessException("The invoice prefix must be 2-5 letters or digits, for example INV.");
        }
        if (notifyDueDays < 0 || notifyDueDays > 60) {
            throw new BusinessException("Reminder lead time must be between 0 and 60 days.");
        }

        user.setCurrency(cleanCurrency);
        user.setTheme(cleanTheme);
        user.setInvoicePrefix(prefix);
        user.setInvoiceNotes(blankToNull(invoiceNotes));
        user.setNotifyEmail(notifyEmail);
        user.setNotifyDueDays(notifyDueDays);
        userDAO.updateSettings(user);
        return getById(userId);
    }

    /** Lightweight endpoint used by the theme toggle so it persists server-side. */
    public void updateTheme(int userId, String theme) throws SQLException {
        User user = getById(userId);
        String cleanTheme = theme == null ? "dark" : theme.trim().toLowerCase();
        if (!ALLOWED_THEMES.contains(cleanTheme)) {
            throw new BusinessException("Theme must be dark, light or system.");
        }
        user.setTheme(cleanTheme);
        userDAO.updateSettings(user);
    }

    public void touchLastLogin(int userId) throws SQLException {
        userDAO.touchLastLogin(userId);
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
