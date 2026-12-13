package com.billbuddy.web;

import com.billbuddy.service.DashboardService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;
import java.util.Map;

/**
 * The single call that populates the whole dashboard.
 *
 * <p>One endpoint (instead of ten small ones) means one round trip, one loading
 * state and a consistent "as of" moment for every number on the page.</p>
 */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> dashboard(
            @RequestParam(defaultValue = "this_month") String range,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) throws SQLException {
        return ApiResponse.ok(dashboardService.build(range, from, to));
    }
}
