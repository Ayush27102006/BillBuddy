package com.billbuddy.web;

import com.billbuddy.exception.BusinessException;
import com.billbuddy.model.User;
import com.billbuddy.security.RememberMeService;
import com.billbuddy.security.UserContextFilter;
import com.billbuddy.service.AuthService;
import com.billbuddy.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Registration, login, logout and password change. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final UserService userService;
    private final RememberMeService rememberMeService;

    public AuthController(AuthService authService, UserService userService, RememberMeService rememberMeService) {
        this.authService = authService;
        this.userService = userService;
        this.rememberMeService = rememberMeService;
    }

    // ------------------------------------------------------------------
    // Request payloads (Java records + Bean Validation)
    // ------------------------------------------------------------------

    public record RegisterRequest(
            @NotBlank(message = "Your full name is required.")
            @Size(max = 100, message = "That name is too long.")
            String fullName,

            @NotBlank(message = "Email is required.")
            @Email(message = "Enter a valid email address.")
            String email,

            @NotBlank(message = "Username is required.")
            @Size(min = 3, max = 30, message = "Username must be 3-30 characters.")
            String username,

            @NotBlank(message = "Password is required.")
            @Size(min = 8, message = "Password must be at least 8 characters.")
            String password,

            String phone
    ) {
    }

    public record LoginRequest(
            @NotBlank(message = "Enter your username or email.")
            String identifier,

            @NotBlank(message = "Enter your password.")
            String password,

            boolean rememberMe
    ) {
    }

    public record ChangePasswordRequest(
            @NotBlank(message = "Enter your current password.") String currentPassword,
            @NotBlank(message = "Enter a new password.") String newPassword,
            @NotBlank(message = "Confirm the new password.") String confirmPassword
    ) {
    }

    // ------------------------------------------------------------------
    // Endpoints
    // ------------------------------------------------------------------

    @GetMapping("/csrf")
    public Map<String,String> csrf(org.springframework.security.web.csrf.CsrfToken token) {
        return Map.of("header", token.getHeaderName(), "value", token.getToken());
    }

    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> register(@Valid @RequestBody RegisterRequest request,
                                                        HttpServletRequest httpRequest,
                                                        HttpServletResponse httpResponse) throws SQLException {
        User user = authService.register(request.fullName(), request.email(), request.username(),
                request.password(), request.phone());
        startSession(httpRequest, user);
        return ApiResponse.created(sessionPayload(user), "Welcome to BillBuddy, " + user.getFirstName() + "!");
    }

    @PostMapping("/login")
    public ResponseEntity<Map<String, Object>> login(@Valid @RequestBody LoginRequest request,
                                                     HttpServletRequest httpRequest,
                                                     HttpServletResponse httpResponse) throws SQLException {
        AuthService.LoginResult result = authService.login(request.identifier(), request.password());
        startSession(httpRequest, result.user());
        if (request.rememberMe()) {
            rememberMeService.issue(httpResponse, result.user().getUserId());
        } else {
            rememberMeService.clear(httpResponse);
        }
        String message = result.passwordUpgraded()
                ? "Signed in. Your password was upgraded to secure hashing."
                : "Welcome back, " + result.user().getFirstName() + "!";
        Map<String, Object> body = sessionPayload(result.user());
        body.put("message", message);
        return ApiResponse.ok(body);
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, Object>> logout(HttpServletRequest request,
                                                     HttpServletResponse httpResponse) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        rememberMeService.clear(httpResponse);
        return ApiResponse.message("You have been signed out.");
    }

    /**
     * Lightweight probe used by every page on load.
     *
     * <p>Returns {@code authenticated:false} instead of 401 so the frontend can
     * redirect to the login page without treating it as an error.</p>
     */
    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> status(HttpServletRequest request) throws SQLException {
        HttpSession session = request.getSession(false);
        Object userId = session == null ? null : session.getAttribute(UserContextFilter.SESSION_USER_ID);
        Map<String, Object> body = new LinkedHashMap<>();
        if (userId == null) {
            body.put("authenticated", false);
            return ResponseEntity.ok(body);
        }
        int id = (Integer) userId;
        body.put("authenticated", true);
        try {
            body.put("user", userSummary(userService.getById(id)));
        } catch (BusinessException e) {
            body.put("authenticated", false);
            session.invalidate();
        }
        return ResponseEntity.ok(body);
    }

    @PostMapping("/change-password")
    public ResponseEntity<Map<String, Object>> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                                             HttpServletRequest httpRequest) throws SQLException {
        int userId = SessionUser.id(httpRequest);
        authService.changePassword(userId, request.currentPassword(), request.newPassword(), request.confirmPassword());
        return ApiResponse.message("Your password has been updated.");
    }

    /** Convenience endpoint for the top bar avatar and the profile menu. */
    @GetMapping("/me")
    public ResponseEntity<Map<String, Object>> me(HttpServletRequest request) throws SQLException {
        return ApiResponse.ok(userSummary(userService.getById(SessionUser.id(request))));
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private void startSession(HttpServletRequest request, User user) {
        HttpSession oldSession = request.getSession(false);
        if (oldSession != null) {
            oldSession.invalidate();          // prevent session fixation
        }
        HttpSession session = request.getSession(true);
        session.setAttribute(UserContextFilter.SESSION_USER_ID, user.getUserId());
        session.setAttribute(UserContextFilter.SESSION_USERNAME, user.getUsername());
        session.setAttribute(UserContextFilter.SESSION_DISPLAY_NAME, user.getName());
        session.setMaxInactiveInterval(8 * 60 * 60);
    }

    private Map<String, Object> sessionPayload(User user) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("user", userSummary(user));
        payload.put("theme", user.getTheme());
        return payload;
    }

    static Map<String, Object> userSummary(User user) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("userId", user.getUserId());
        summary.put("username", user.getUsername());
        summary.put("name", user.getName());
        summary.put("firstName", user.getFirstName());
        summary.put("email", user.getEmail());
        summary.put("phone", user.getPhone());
        summary.put("address", user.getAddress());
        summary.put("businessName", user.getBusinessName());
        summary.put("businessAddress", user.getBusinessAddress());
        summary.put("businessPhone", user.getBusinessPhone());
        summary.put("businessEmail", user.getBusinessEmail());
        summary.put("gstNumber", user.getGstNumber());
        summary.put("currency", user.getCurrency());
        summary.put("theme", user.getTheme());
        summary.put("invoicePrefix", user.getInvoicePrefix());
        summary.put("invoiceNotes", user.getInvoiceNotes());
        summary.put("notifyEmail", user.isNotifyEmail());
        summary.put("notifyDueDays", user.getNotifyDueDays());
        summary.put("createdAt", user.getCreatedAt() == null ? null : user.getCreatedAt().toString());
        summary.put("lastLoginAt", user.getLastLoginAt() == null ? null : user.getLastLoginAt().toString());
        return summary;
    }
}
