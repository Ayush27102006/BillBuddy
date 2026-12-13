package com.billbuddy.dao;

import com.billbuddy.model.Bill;
import com.billbuddy.model.Reminder;
import com.billbuddy.util.AppContext;
import com.billbuddy.util.DBConnection;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** SQL for recurring {@code bills} and the {@code reminders} notification centre. */
public class BillDAO {

    // ================= BILLS =================

    public int addBill(Bill bill) throws SQLException {
        String sql = """
                INSERT INTO bills (user_id, bill_name, category, amount, frequency, recurring,
                                   due_date, next_due_date, status, payment_method, auto_generate, notes)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        DBConnection.log(sql);
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, bill.getBillName());
            ps.setString(3, bill.getCategory());
            ps.setBigDecimal(4, bill.getAmount());
            ps.setString(5, bill.getFrequency());
            ps.setBoolean(6, bill.isActive());
            ps.setString(7, bill.getDueDate());
            ps.setString(8, bill.getNextDueDate());
            ps.setString(9, bill.getStatus() == null ? "ACTIVE" : bill.getStatus());
            ps.setString(10, bill.getPaymentMethod());
            ps.setBoolean(11, bill.isAutoGenerate());
            ps.setString(12, bill.getNotes());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                return rs.next() ? rs.getInt(1) : -1;
            }
        }
    }

    public List<Bill> getAllBills() throws SQLException {
        String sql = "SELECT * FROM bills WHERE user_id = ? ORDER BY next_due_date ASC, bill_id DESC";
        return queryBills(sql, ps -> ps.setInt(1, AppContext.getUserId()));
    }

    public Bill getBillById(int billId) throws SQLException {
        String sql = "SELECT * FROM bills WHERE bill_id = ? AND user_id = ?";
        List<Bill> list = queryBills(sql, ps -> {
            ps.setInt(1, billId);
            ps.setInt(2, AppContext.getUserId());
        });
        return list.isEmpty() ? null : list.get(0);
    }

    public boolean updateBill(Bill bill) throws SQLException {
        String sql = """
                UPDATE bills SET bill_name = ?, category = ?, amount = ?, frequency = ?,
                    due_date = ?, next_due_date = ?, status = ?, payment_method = ?,
                    auto_generate = ?, notes = ?
                WHERE bill_id = ? AND user_id = ?
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, bill.getBillName());
            ps.setString(2, bill.getCategory());
            ps.setBigDecimal(3, bill.getAmount());
            ps.setString(4, bill.getFrequency());
            ps.setString(5, bill.getDueDate());
            ps.setString(6, bill.getNextDueDate());
            ps.setString(7, bill.getStatus());
            ps.setString(8, bill.getPaymentMethod());
            ps.setBoolean(9, bill.isAutoGenerate());
            ps.setString(10, bill.getNotes());
            ps.setInt(11, bill.getBillId());
            ps.setInt(12, AppContext.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean updateBillSchedule(int billId, String nextDueDate, String lastPaidDate, String status) throws SQLException {
        String sql = "UPDATE bills SET next_due_date = ?, last_paid_date = ?, status = ? "
                + "WHERE bill_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, nextDueDate);
            ps.setString(2, lastPaidDate);
            ps.setString(3, status);
            ps.setInt(4, billId);
            ps.setInt(5, AppContext.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean setBillStatus(int billId, String status) throws SQLException {
        String sql = "UPDATE bills SET status = ? WHERE bill_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setInt(2, billId);
            ps.setInt(3, AppContext.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean deleteBill(int billId) throws SQLException {
        String sql = "DELETE FROM bills WHERE bill_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, billId);
            ps.setInt(2, AppContext.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    /** Active bills whose next due date is within the given window (scheduler). */
    public List<Bill> getBillsDueWithin(int days) throws SQLException {
        String sql = "SELECT * FROM bills WHERE user_id = ? AND status = 'ACTIVE' "
                + "AND next_due_date BETWEEN CURDATE() AND DATE_ADD(CURDATE(), INTERVAL ? DAY) "
                + "ORDER BY next_due_date";
        return queryBills(sql, ps -> {
            ps.setInt(1, AppContext.getUserId());
            ps.setInt(2, days);
        });
    }

    public List<Bill> getUpcomingBills(int limit) throws SQLException {
        String sql = "SELECT * FROM bills WHERE user_id = ? AND status = 'ACTIVE' "
                + "ORDER BY next_due_date ASC LIMIT ?";
        return queryBills(sql, ps -> {
            ps.setInt(1, AppContext.getUserId());
            ps.setInt(2, limit);
        });
    }

    public BigDecimal getMonthlyRecurringTotal() throws SQLException {
        String sql = """
                SELECT COALESCE(SUM(
                    CASE frequency
                        WHEN 'WEEKLY'  THEN amount * 4
                        WHEN 'YEARLY'  THEN amount / 12
                        ELSE amount
                    END), 0)
                FROM bills WHERE user_id = ? AND status = 'ACTIVE'
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBigDecimal(1) : BigDecimal.ZERO;
            }
        }
    }

    // ================= REMINDERS =================

    /**
     * Inserts a reminder if an equivalent one does not exist yet. Returns true
     * when a new row was created. The UNIQUE key on the table plus this check
     * make the operation idempotent across restarts.
     */
    public boolean createReminderIfAbsent(Reminder reminder) throws SQLException {
        String sql = """
                INSERT IGNORE INTO reminders
                    (user_id, bill_id, invoice_id, reminder_date, reminder_type, reminder_status,
                     sent_at, title, message, link, amount)
                VALUES (?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, ?, ?, ?, ?)
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            setNullableInt(ps, 2, reminder.getBillId());
            setNullableInt(ps, 3, reminder.getInvoiceId());
            ps.setString(4, reminder.getReminderDate());
            ps.setString(5, reminder.getReminderType());
            ps.setString(6, reminder.getReminderStatus() == null ? "PENDING" : reminder.getReminderStatus());
            ps.setString(7, reminder.getTitle());
            ps.setString(8, reminder.getMessage());
            ps.setString(9, reminder.getLink());
            ps.setBigDecimal(10, reminder.getAmount());
            return ps.executeUpdate() > 0;
        }
    }

    public List<Reminder> getReminders(int limit) throws SQLException {
        String sql = "SELECT * FROM reminders WHERE user_id = ? ORDER BY read_at IS NOT NULL, reminder_date DESC LIMIT ?";
        return queryReminders(sql, ps -> {
            ps.setInt(1, AppContext.getUserId());
            ps.setInt(2, limit);
        });
    }

    public int countUnread() throws SQLException {
        String sql = "SELECT COUNT(*) FROM reminders WHERE user_id = ? AND read_at IS NULL AND reminder_date <= CURDATE()";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    public boolean markRead(int reminderId) throws SQLException {
        String sql = "UPDATE reminders SET read_at = CURRENT_TIMESTAMP, reminder_status = 'READ' "
                + "WHERE reminder_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, reminderId);
            ps.setInt(2, AppContext.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    public int markAllRead() throws SQLException {
        String sql = "UPDATE reminders SET read_at = CURRENT_TIMESTAMP, reminder_status = 'READ' "
                + "WHERE user_id = ? AND read_at IS NULL";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            return ps.executeUpdate();
        }
    }

    public boolean deleteReminder(int reminderId) throws SQLException {
        String sql = "DELETE FROM reminders WHERE reminder_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, reminderId);
            ps.setInt(2, AppContext.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    // ================= HELPERS =================

    @FunctionalInterface
    private interface Binder {
        void bind(PreparedStatement ps) throws SQLException;
    }

    private void setNullableInt(PreparedStatement ps, int index, Integer value) throws SQLException {
        if (value == null) {
            ps.setNull(index, Types.INTEGER);
        } else {
            ps.setInt(index, value);
        }
    }

    private List<Bill> queryBills(String sql, Binder binder) throws SQLException {
        List<Bill> list = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            binder.bind(ps);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapBill(rs));
                }
            }
        }
        return list;
    }

    private List<Reminder> queryReminders(String sql, Binder binder) throws SQLException {
        List<Reminder> list = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            binder.bind(ps);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapReminder(rs));
                }
            }
        }
        return list;
    }

    private Bill mapBill(ResultSet rs) throws SQLException {
        Bill b = new Bill();
        b.setBillId(rs.getInt("bill_id"));
        b.setUserId(rs.getInt("user_id"));
        b.setBillName(rs.getString("bill_name"));
        b.setCategory(rs.getString("category"));
        b.setAmount(rs.getBigDecimal("amount"));
        b.setFrequency(rs.getString("frequency"));
        b.setDueDate(rs.getString("due_date"));
        b.setNextDueDate(rs.getString("next_due_date"));
        b.setLastPaidDate(rs.getString("last_paid_date"));
        b.setStatus(rs.getString("status"));
        b.setPaymentMethod(rs.getString("payment_method"));
        b.setAutoGenerate(rs.getBoolean("auto_generate"));
        b.setNotes(rs.getString("notes"));
        return b;
    }

    private Reminder mapReminder(ResultSet rs) throws SQLException {
        Reminder r = new Reminder();
        r.setReminderId(rs.getInt("reminder_id"));
        r.setUserId(rs.getInt("user_id"));
        r.setBillId((Integer) rs.getObject("bill_id"));
        r.setInvoiceId((Integer) rs.getObject("invoice_id"));
        r.setReminderDate(rs.getString("reminder_date"));
        r.setReminderType(rs.getString("reminder_type"));
        r.setReminderStatus(rs.getString("reminder_status"));
        Timestamp sent = rs.getTimestamp("sent_at");
        r.setSentAt(sent == null ? null : sent.toString());
        Timestamp read = rs.getTimestamp("read_at");
        r.setReadAt(read == null ? null : read.toString());
        r.setTitle(rs.getString("title"));
        r.setMessage(rs.getString("message"));
        r.setLink(rs.getString("link"));
        r.setAmount(rs.getBigDecimal("amount"));
        return r;
    }
}
