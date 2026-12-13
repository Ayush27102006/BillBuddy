package com.billbuddy.web;

import com.billbuddy.model.User;
import com.billbuddy.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.sql.SQLException;
import java.util.Map;

/** Profile and settings persistence (both pages write straight to the database). */
@RestController
public class ProfileController {

    private final UserService userService;

    public ProfileController(UserService userService) {
        this.userService = userService;
    }

    public record ProfileRequest(
            @NotBlank(message = "Your full name is required.") String fullName,
            @NotBlank(message = "Email is required.")
            @Email(message = "Enter a valid email address.") String email,
            String phone,
            String address,
            String businessName,
            String businessAddress,
            String businessPhone,
            String businessEmail,
            String gstNumber
    ) {
    }

    public record SettingsRequest(
            String currency,
            String theme,
            String invoicePrefix,
            String invoiceNotes,
            boolean notifyEmail,
            int notifyDueDays
    ) {
    }

    public record ThemeRequest(String theme) {
    }

    // ------------------------------------------------------------------
    // Profile
    // ------------------------------------------------------------------

    @GetMapping("/api/profile")
    public ResponseEntity<Map<String, Object>> profile(HttpServletRequest request) throws SQLException {
        User user = userService.getById(SessionUser.id(request));
        return ApiResponse.ok(AuthController.userSummary(user));
    }

    @PutMapping("/api/profile")
    public ResponseEntity<Map<String, Object>> updateProfile(@Valid @RequestBody ProfileRequest body,
                                                             HttpServletRequest request) throws SQLException {
        int userId = SessionUser.id(request);
        User user = userService.updateProfile(userId, body.fullName(), body.email(), body.phone(),
                body.address(), body.businessName(), body.businessAddress(), body.businessPhone(),
                body.businessEmail(), body.gstNumber());
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.setAttribute(com.billbuddy.security.UserContextFilter.SESSION_DISPLAY_NAME, user.getName());
        }
        return ApiResponse.ok(AuthController.userSummary(user));
    }

    // ------------------------------------------------------------------
    // Settings
    // ------------------------------------------------------------------

    @GetMapping("/api/settings")
    public ResponseEntity<Map<String, Object>> settings(HttpServletRequest request) throws SQLException {
        User user = userService.getById(SessionUser.id(request));
        return ApiResponse.ok(AuthController.userSummary(user));
    }

    @PutMapping("/api/settings")
    public ResponseEntity<Map<String, Object>> updateSettings(@Valid @RequestBody SettingsRequest body,
                                                              HttpServletRequest request) throws SQLException {
        User user = userService.updateSettings(SessionUser.id(request), body.currency(), body.theme(),
                body.invoicePrefix(), body.invoiceNotes(), body.notifyEmail(), body.notifyDueDays());
        return ApiResponse.ok(AuthController.userSummary(user));
    }

    /** Called by the light/dark toggle so the preference survives a reload. */
    @PutMapping("/api/profile/theme")
    public ResponseEntity<Map<String, Object>> theme(@RequestBody ThemeRequest body,
                                                     HttpServletRequest request) throws SQLException {
        userService.updateTheme(SessionUser.id(request), body.theme());
        return ApiResponse.message("Theme preference saved.");
    }
}
