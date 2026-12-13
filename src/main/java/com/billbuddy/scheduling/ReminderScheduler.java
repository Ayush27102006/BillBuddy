package com.billbuddy.scheduling;

import com.billbuddy.model.User;
import com.billbuddy.service.ReminderService;
import com.billbuddy.service.UserService;
import com.billbuddy.util.AppContext;
import com.billbuddy.util.DBConnection;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Background reminder generation.
 *
 * <p>Two syllabus ideas meet here:
 * <ul>
 *   <li>{@code @Scheduled} (Spring) drives an hourly scan.</li>
 *   <li>Inside the scan, an explicit {@link ExecutorService} built from
 *       {@link Thread} / {@link Runnable} fans the work out per user, and an
 *       {@link AtomicInteger} (synchronisation) counts what was created.</li>
 * </ul>
 * Each worker sets its own {@link AppContext} user id because the ThreadLocal is
 * per-thread — a classic concurrency pitfall handled deliberately.</p>
 *
 * <p>Idempotency: reminder inserts use {@code INSERT IGNORE} against a unique
 * key, so restarting the app or running the scan twice never duplicates rows.</p>
 */
@Component
public class ReminderScheduler {

    private static final Logger LOG = LoggerFactory.getLogger(ReminderScheduler.class);

    private final ReminderService reminderService;
    private final UserService userService;
    private final boolean enabled;
    private final int dueSoonDays;

    public ReminderScheduler(ReminderService reminderService,
                             UserService userService,
                             @Value("${app.reminders.enabled:true}") boolean enabled,
                             @Value("${app.reminders.due-soon-days:7}") int dueSoonDays) {
        this.reminderService = reminderService;
        this.userService = userService;
        this.enabled = enabled;
        this.dueSoonDays = dueSoonDays;
    }

    /** Runs at startup and then every hour (configurable in application.properties). */
    @Scheduled(initialDelayString = "${app.reminders.initial-delay-ms:15000}",
            fixedDelayString = "${app.reminders.interval-ms:3600000}")
    public void hourlyScan() {
        if (!enabled) {
            return;
        }
        try {
            int total = scanAllUsers();
            if (total > 0) {
                LOG.info("Reminder scan created {} new reminder(s)", total);
            }
        } catch (Exception e) {
            // A scheduler must never kill the application because of one bad run.
            LOG.warn("Reminder scan failed: {}", e.getMessage());
        }
    }

    /**
     * Fans out one Runnable per user across the worker pool and waits for all of
     * them, so the log line reflects a complete scan.
     *
     * @return total number of reminders created
     */
    public int scanAllUsers() {
        if (!DBConnection.testConnection()) {
            LOG.warn("Skipping reminder scan: the database is not reachable.");
            return 0;
        }
        List<Integer> userIds = loadUserIds();
        AtomicInteger created = new AtomicInteger();

        // A pool per scan: it always starts fresh, so a future run can never be
        // rejected because a previous run shut the executor down.
        ExecutorService workers = Executors.newFixedThreadPool(
                Math.min(4, Math.max(1, userIds.size())), runnable -> {
                    Thread thread = new Thread(runnable, "billbuddy-reminder-worker");
                    thread.setDaemon(true);
                    return thread;
                });
        try {
            for (Integer userId : userIds) {
                workers.submit(() -> {
                    try {
                        AppContext.setUserId(userId);            // per-thread binding
                        created.addAndGet(reminderService.scan(userId, dueSoonDays));
                    } catch (Exception e) {
                        LOG.warn("Reminder scan failed for user {}: {}", userId, e.getMessage());
                    } finally {
                        AppContext.clear();
                    }
                });
            }
            workers.shutdown();
            if (!workers.awaitTermination(60, TimeUnit.SECONDS)) {
                LOG.warn("Reminder workers did not finish within 60 seconds.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            workers.shutdownNow();
        }
        return created.get();
    }

    private List<Integer> loadUserIds() {
        List<Integer> ids = new ArrayList<>();
        String sql = "SELECT user_id FROM users ORDER BY user_id";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                ids.add(rs.getInt(1));
            }
        } catch (Exception e) {
            LOG.warn("Could not list users for the reminder scan: {}", e.getMessage());
        }
        return ids;
    }

    /** Unused hook kept for symmetry with the user service (viva: composition). */
    public User loadUser(int userId) {
        try {
            return userService.getById(userId);
        } catch (Exception e) {
            return null;
        }
    }

    @PreDestroy
    public void shutdown() {
        // Each scan owns its executor; nothing long-lived to stop here.
    }
}
