package com.billbuddy.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;

/**
 * "Remember me" without an extra database table.
 *
 * <p>The cookie contains {@code userId:expiryEpochSeconds} and an HMAC-SHA256
 * signature produced with a server-side secret. A tampered cookie fails the
 * signature check, so the user id cannot be forged. Expiry is embedded and
 * verified, and the cookie is HttpOnly + SameSite=Lax.</p>
 *
 * <p>Syllabus: string handling, wrappers, exceptions, cryptography API,
 * static utility methods.</p>
 */
@Service
public class RememberMeService {

    public static final String COOKIE_NAME = "BILLBUDDY_REMEMBER";

    private final byte[] secret;
    private final int days;

    public RememberMeService(@Value("${app.security.remember-secret}") String secret,
                             @Value("${app.session.remember-days:30}") int days) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.days = days;
    }

    /** Issues the cookie after a successful login with "remember me" ticked. */
    public void issue(HttpServletResponse response, int userId) {
        long expiry = Instant.now().getEpochSecond() + days * 24L * 60L * 60L;
        String payload = userId + ":" + expiry;
        String token = payload + ":" + sign(payload);

        Cookie cookie = new Cookie(COOKIE_NAME, token);
        cookie.setHttpOnly(true);
        cookie.setSecure(true);
        cookie.setAttribute("SameSite", "Lax");
        cookie.setPath("/");
        cookie.setMaxAge(days * 24 * 60 * 60);
        response.addCookie(cookie);
    }

    /** Returns the remembered user id, or {@code null} when absent/invalid/expired. */
    public Integer readUserId(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (!COOKIE_NAME.equals(cookie.getName())) {
                continue;
            }
            String[] parts = cookie.getValue().split(":");
            if (parts.length != 3) {
                return null;
            }
            String payload = parts[0] + ":" + parts[1];
            if (!MessageDigest.isEqual(sign(payload).getBytes(StandardCharsets.UTF_8),
                    parts[2].getBytes(StandardCharsets.UTF_8))) {
                return null;
            }
            try {
                long expiry = Long.parseLong(parts[1]);
                if (expiry < Instant.now().getEpochSecond()) {
                    return null;
                }
                return Integer.parseInt(parts[0]);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    public void clear(HttpServletResponse response) {
        Cookie cookie = new Cookie(COOKIE_NAME, "");
        cookie.setHttpOnly(true);
        cookie.setSecure(true);
        cookie.setAttribute("SameSite", "Lax");
        cookie.setPath("/");
        cookie.setMaxAge(0);
        response.addCookie(cookie);
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to sign the remember-me cookie", e);
        }
    }
}
