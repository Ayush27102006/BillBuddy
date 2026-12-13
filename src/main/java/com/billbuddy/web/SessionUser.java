package com.billbuddy.web;

import com.billbuddy.exception.BusinessException;
import com.billbuddy.security.UserContextFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/** Reads the signed-in user out of the HTTP session. */
public final class SessionUser {

    private SessionUser() {
    }

    public static int id(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            Object value = session.getAttribute(UserContextFilter.SESSION_USER_ID);
            if (value instanceof Integer id) {
                return id;
            }
        }
        throw new BusinessException("Your session has expired. Please sign in again.");
    }

    public static String username(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            Object value = session.getAttribute(UserContextFilter.SESSION_USERNAME);
            if (value != null) {
                return value.toString();
            }
        }
        return null;
    }
}
