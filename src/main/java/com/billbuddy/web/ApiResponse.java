package com.billbuddy.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Every JSON response uses the same envelope:
 * {@code {"success": true, "data": ...}} or {@code {"success": false, "message": "..."}}.
 *
 * <p>A single shape means the frontend has one {@code api()} helper instead of
 * handling ad-hoc responses per endpoint.</p>
 */
public final class ApiResponse {

    private ApiResponse() {
    }

    public static ResponseEntity<Map<String, Object>> ok(Object data) {
        return ResponseEntity.ok(body(true, data, null));
    }

    public static ResponseEntity<Map<String, Object>> created(Object data, String message) {
        Map<String, Object> body = body(true, data, message);
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    public static ResponseEntity<Map<String, Object>> message(String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", true);
        body.put("message", message);
        return ResponseEntity.ok(body);
    }

    public static ResponseEntity<Map<String, Object>> error(HttpStatus status, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", false);
        body.put("message", message);
        body.put("status", status.value());
        return ResponseEntity.status(status).body(body);
    }

    private static Map<String, Object> body(boolean success, Object data, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", success);
        if (message != null) {
            body.put("message", message);
        }
        body.put("data", data);
        return body;
    }
}
