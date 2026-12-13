package com.billbuddy.web;

import com.billbuddy.model.Reminder;
import com.billbuddy.service.ReminderService;
import com.billbuddy.util.FormatUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The notification centre: list, unread count, mark read, manual reminder. */
@RestController
@RequestMapping("/api/reminders")
public class ReminderController {

    private final ReminderService reminderService;

    public ReminderController(ReminderService reminderService) {
        this.reminderService = reminderService;
    }

    public record ReminderRequest(@NotBlank(message = "A reminder needs a title.") String title,
                                  String message,
                                  String date,
                                  String link) {
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> list(@RequestParam(defaultValue = "50") int limit)
            throws SQLException {
        List<Reminder> reminders = reminderService.getReminders(limit);
        List<Map<String, Object>> rows = new ArrayList<>();
        int unread = 0;
        for (Reminder reminder : reminders) {
            rows.add(toRow(reminder));
            if (!reminder.isRead()) {
                unread++;
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("reminders", rows);
        data.put("unread", reminderService.countUnread());
        data.put("unreadInPage", unread);
        data.put("total", rows.size());
        return ApiResponse.ok(data);
    }

    /** Runs the same idempotent scan the scheduler uses, on demand. */
    @PostMapping("/scan")
    public ResponseEntity<Map<String, Object>> scan() throws SQLException {
        int created = reminderService.scan();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("created", created);
        data.put("unread", reminderService.countUnread());
        data.put("message", created == 0 ? "Everything is up to date."
                : created + " new reminder" + (created == 1 ? "" : "s") + " created.");
        return ApiResponse.ok(data);
    }

    @PostMapping("/{id}/read")
    public ResponseEntity<Map<String, Object>> markRead(@PathVariable int id) throws SQLException {
        reminderService.markRead(id);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("unread", reminderService.countUnread());
        return ApiResponse.ok(data);
    }

    @PostMapping("/read-all")
    public ResponseEntity<Map<String, Object>> markAllRead() throws SQLException {
        int updated = reminderService.markAllRead();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("updated", updated);
        data.put("unread", reminderService.countUnread());
        return ApiResponse.ok(data);
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> create(@Valid @RequestBody ReminderRequest request)
            throws SQLException {
        reminderService.createManual(request.title(), request.message(), request.date(), request.link());
        return ApiResponse.created(Map.of("created", true), "Reminder added.");
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, Object>> delete(@PathVariable int id) throws SQLException {
        reminderService.delete(id);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("deleted", id);
        data.put("unread", reminderService.countUnread());
        return ApiResponse.ok(data);
    }

    private Map<String, Object> toRow(Reminder reminder) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("reminderId", reminder.getReminderId());
        row.put("type", reminder.getReminderType());
        row.put("status", reminder.getReminderStatus());
        row.put("title", reminder.getTitle());
        row.put("message", reminder.getMessage());
        row.put("date", reminder.getReminderDate());
        row.put("prettyDate", FormatUtils.prettyDate(reminder.getReminderDate()));
        row.put("link", reminder.getLink());
        row.put("amount", reminder.getAmount());
        row.put("amountFormatted", FormatUtils.currency(reminder.getAmount()));
        row.put("read", reminder.isRead());
        row.put("invoiceId", reminder.getInvoiceId());
        row.put("billId", reminder.getBillId());
        return row;
    }
}
