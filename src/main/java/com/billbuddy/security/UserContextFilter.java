package com.billbuddy.security;

import com.billbuddy.util.AppContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Bridges the HTTP session to the rest of the application.
 *
 * <p>Two things happen for every request:
 * <ol>
 *   <li>If the session holds a {@code userId}, an {@code Authentication} is put
 *       into the Spring Security context so {@code .authenticated()} rules pass.</li>
 *   <li>{@link AppContext} is filled with that id so every DAO query is
 *       automatically scoped to the owner, and cleared again in {@code finally}
 *       (Tomcat reuses threads — a leaked ThreadLocal would leak data).</li>
 * </ol>
 * When there is no session but a valid "remember me" cookie exists, the session
 * is silently recreated.</p>
 */
@Component
public class UserContextFilter extends OncePerRequestFilter {

    public static final String SESSION_USER_ID = "userId";
    public static final String SESSION_USERNAME = "username";
    public static final String SESSION_DISPLAY_NAME = "displayName";

    private final RememberMeService rememberMeService;

    public UserContextFilter(RememberMeService rememberMeService) {
        this.rememberMeService = rememberMeService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Integer userId = resolveUserId(request, response);
        try {
            if (userId != null) {
                AppContext.setUserId(userId);
                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(String.valueOf(userId), null,
                                List.of(new SimpleGrantedAuthority("ROLE_USER")));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
            AppContext.clear();
        }
    }

    private Integer resolveUserId(HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            Object value = session.getAttribute(SESSION_USER_ID);
            if (value instanceof Integer id) {
                return id;
            }
        }
        // No session: try the signed remember-me cookie.
        Integer remembered = rememberMeService.readUserId(request);
        if (remembered != null) {
            HttpSession fresh = request.getSession(true);
            fresh.setAttribute(SESSION_USER_ID, remembered);
            return remembered;
        }
        return null;
    }
}
