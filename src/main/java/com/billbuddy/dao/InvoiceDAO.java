package com.billbuddy.dao;

import com.billbuddy.model.Invoice;
import com.billbuddy.model.InvoiceItem;
import com.billbuddy.util.AppContext;
import com.billbuddy.util.DBConnection;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * SQL for {@code invoices} and {@code invoice_items}.
 *
 * <p>Invoice + items are always written in ONE database transaction so a
 * failure can never leave a half-saved invoice behind (atomicity).</p>
 */
public class InvoiceDAO {

    private static final String SELECT_BASE = """
            SELECT i.*, c.name AS customer_name, c.email AS customer_email
            FROM invoices i
            JOIN customers c ON i.customer_id = c.customer_id
            """;

    // ------------------------------------------------------------------
    // Create
    // ------------------------------------------------------------------

    public int addInvoice(Invoice invoice) throws SQLException {
        Connection conn = null;
        try {
            conn = DBConnection.getConnection();
            conn.setAutoCommit(false);

            String invoiceSql = """
                    INSERT INTO invoices (user_id, invoice_number, customer_id, subtotal, discount,
                        gst_amount, gst_percent, total_amount, amount_paid, invoice_date, due_date, status, notes)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """;
            DBConnection.log(invoiceSql);
            int invoiceId;
            try (PreparedStatement ps = conn.prepareStatement(invoiceSql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setInt(1, AppContext.getUserId());
                ps.setString(2, invoice.getInvoiceNumber());
                ps.setInt(3, invoice.getCustomerId());
                ps.setBigDecimal(4, invoice.getSubtotal());
                ps.setBigDecimal(5, invoice.getDiscount());
                ps.setBigDecimal(6, invoice.getGstAmount());
                ps.setBigDecimal(7, invoice.getGstPercent());
                ps.setBigDecimal(8, invoice.getTotalAmount());
                ps.setBigDecimal(9, invoice.getAmountPaid());
                ps.setString(10, invoice.getInvoiceDate());
                ps.setString(11, invoice.getDueDate());
                ps.setString(12, invoice.getStatus());
                ps.setString(13, invoice.getNotes());
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("Failed to obtain the new invoice id.");
                    }
                    invoiceId = keys.getInt(1);
                }
            }

            insertItems(conn, invoiceId, invoice.getItems());

            conn.commit();
            return invoiceId;
        } catch (SQLException e) {
            rollbackQuietly(conn);
            throw e;
        } finally {
            closeTransaction(conn);
        }
    }

    private void insertItems(Connection conn, int invoiceId, List<InvoiceItem> items) throws SQLException {
        if (items == null || items.isEmpty()) {
            return;
        }
        String itemSql = "INSERT INTO invoice_items (invoice_id, item_name, quantity, unit_price, subtotal) "
                + "VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(itemSql)) {
            for (InvoiceItem item : items) {
                ps.setInt(1, invoiceId);
                ps.setString(2, item.getItemName());
                ps.setInt(3, item.getQuantity());
                ps.setBigDecimal(4, item.getUnitPrice());
                ps.setBigDecimal(5, item.getSubtotal());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    // ------------------------------------------------------------------
    // Update (invoice header + replace items atomically)
    // ------------------------------------------------------------------

    public boolean updateInvoice(Invoice invoice) throws SQLException {
        Connection conn = null;
        try {
            conn = DBConnection.getConnection();
            conn.setAutoCommit(false);

            String sql = """
                    UPDATE invoices SET customer_id = ?, subtotal = ?, discount = ?, gst_amount = ?,
                        gst_percent = ?, total_amount = ?, invoice_date = ?, due_date = ?, status = ?, notes = ?
                    WHERE invoice_id = ? AND user_id = ? AND status NOT IN ('PAID','CANCELLED')
                    """;
            int updated;
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, invoice.getCustomerId());
                ps.setBigDecimal(2, invoice.getSubtotal());
                ps.setBigDecimal(3, invoice.getDiscount());
                ps.setBigDecimal(4, invoice.getGstAmount());
                ps.setBigDecimal(5, invoice.getGstPercent());
                ps.setBigDecimal(6, invoice.getTotalAmount());
                ps.setString(7, invoice.getInvoiceDate());
                ps.setString(8, invoice.getDueDate());
                ps.setString(9, invoice.getStatus());
                ps.setString(10, invoice.getNotes());
                ps.setInt(11, invoice.getInvoiceId());
                ps.setInt(12, AppContext.getUserId());
                updated = ps.executeUpdate();
            }
            if (updated == 0) {
                conn.rollback();
                return false;
            }

            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM invoice_items WHERE invoice_id = ?")) {
                ps.setInt(1, invoice.getInvoiceId());
                ps.executeUpdate();
            }
            insertItems(conn, invoice.getInvoiceId(), invoice.getItems());

            conn.commit();
            return true;
        } catch (SQLException e) {
            rollbackQuietly(conn);
            throw e;
        } finally {
            closeTransaction(conn);
        }
    }

    // ------------------------------------------------------------------
    // Reads
    // ------------------------------------------------------------------

    public List<Invoice> getAllInvoices() throws SQLException {
        String sql = SELECT_BASE + "WHERE i.user_id = ? ORDER BY i.invoice_date DESC, i.invoice_id DESC";
        return queryList(sql, ps -> ps.setInt(1, AppContext.getUserId()), false);
    }

    public Invoice getInvoiceById(int invoiceId) throws SQLException {
        String sql = SELECT_BASE + "WHERE i.invoice_id = ? AND i.user_id = ?";
        List<Invoice> list = queryList(sql, ps -> {
            ps.setInt(1, invoiceId);
            ps.setInt(2, AppContext.getUserId());
        }, true);
        return list.isEmpty() ? null : list.get(0);
    }

    public Invoice getInvoiceByNumber(String invoiceNumber) throws SQLException {
        String sql = SELECT_BASE + "WHERE i.invoice_number = ? AND i.user_id = ?";
        List<Invoice> list = queryList(sql, ps -> {
            ps.setString(1, invoiceNumber);
            ps.setInt(2, AppContext.getUserId());
        }, true);
        return list.isEmpty() ? null : list.get(0);
    }

    public List<Invoice> getInvoicesByCustomer(int customerId) throws SQLException {
        String sql = SELECT_BASE + "WHERE i.customer_id = ? AND i.user_id = ? ORDER BY i.invoice_date DESC";
        return queryList(sql, ps -> {
            ps.setInt(1, customerId);
            ps.setInt(2, AppContext.getUserId());
        }, false);
    }

    /** Status / customer / search / date filtering for the Invoices page. */
    public List<Invoice> search(String status, Integer customerId, String search, String from, String to) throws SQLException {
        List<Object> params = new ArrayList<>();
        StringBuilder sql = new StringBuilder(SELECT_BASE).append("WHERE i.user_id = ? ");
        params.add(AppContext.getUserId());

        if (status != null && !status.isBlank() && !"ALL".equalsIgnoreCase(status)) {
            if ("OVERDUE".equalsIgnoreCase(status)) {
                sql.append("AND i.status IN ('UNPAID','PARTIALLY_PAID') AND i.due_date < CURDATE() ");
            } else {
                sql.append("AND i.status = ? ");
                params.add(status.toUpperCase());
            }
        }
        if (customerId != null && customerId > 0) {
            sql.append("AND i.customer_id = ? ");
            params.add(customerId);
        }
        if (search != null && !search.isBlank()) {
            sql.append("AND (i.invoice_number LIKE ? OR c.name LIKE ?) ");
            String like = "%" + search + "%";
            params.add(like);
            params.add(like);
        }
        if (from != null) {
            sql.append("AND i.invoice_date >= ? ");
            params.add(from);
        }
        if (to != null) {
            sql.append("AND i.invoice_date <= ? ");
            params.add(to);
        }
        sql.append("ORDER BY i.invoice_date DESC, i.invoice_id DESC");

        return queryList(sql.toString(), ps -> {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
        }, false);
    }

    /** Invoices that are unpaid and already past their due date (dashboard). */
    public List<Invoice> getOverdueInvoices(int limit) throws SQLException {
        String sql = SELECT_BASE + """
                WHERE i.user_id = ? AND i.status IN ('UNPAID','PARTIALLY_PAID') AND i.due_date < CURDATE()
                ORDER BY i.due_date ASC LIMIT ?
                """;
        return queryList(sql, ps -> {
            ps.setInt(1, AppContext.getUserId());
            ps.setInt(2, limit);
        }, false);
    }

    /** Invoices due within the next N days (dashboard reminders). */
    public List<Invoice> getUpcomingInvoices(int days, int limit) throws SQLException {
        String sql = SELECT_BASE + """
                WHERE i.user_id = ? AND i.status IN ('UNPAID','PARTIALLY_PAID')
                  AND i.due_date BETWEEN CURDATE() AND DATE_ADD(CURDATE(), INTERVAL ? DAY)
                ORDER BY i.due_date ASC LIMIT ?
                """;
        return queryList(sql, ps -> {
            ps.setInt(1, AppContext.getUserId());
            ps.setInt(2, days);
            ps.setInt(3, limit);
        }, false);
    }

    /** Recent invoices for the dashboard. */
    public List<Invoice> getRecentInvoices(int limit) throws SQLException {
        String sql = SELECT_BASE + "WHERE i.user_id = ? ORDER BY i.invoice_id DESC LIMIT ?";
        return queryList(sql, ps -> {
            ps.setInt(1, AppContext.getUserId());
            ps.setInt(2, limit);
        }, false);
    }

    public List<InvoiceItem> getItemsByInvoiceId(int invoiceId) throws SQLException {
        List<InvoiceItem> items = new ArrayList<>();
        String sql = "SELECT ii.* FROM invoice_items ii JOIN invoices i ON ii.invoice_id = i.invoice_id "
                + "WHERE ii.invoice_id = ? AND i.user_id = ? ORDER BY ii.item_id";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, invoiceId);
            ps.setInt(2, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    InvoiceItem item = new InvoiceItem();
                    item.setItemId(rs.getInt("item_id"));
                    item.setInvoiceId(rs.getInt("invoice_id"));
                    item.setItemName(rs.getString("item_name"));
                    item.setQuantity(rs.getInt("quantity"));
                    item.setUnitPrice(rs.getBigDecimal("unit_price"));
                    item.setSubtotal(rs.getBigDecimal("subtotal"));
                    items.add(item);
                }
            }
        }
        return items;
    }

    // ------------------------------------------------------------------
    // Status changes
    // ------------------------------------------------------------------

    public boolean updateInvoicePaymentStatus(int invoiceId, BigDecimal amountPaid, String status) throws SQLException {
        String sql = "UPDATE invoices SET amount_paid = ?, status = ? WHERE invoice_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setBigDecimal(1, amountPaid);
            ps.setString(2, status);
            ps.setInt(3, invoiceId);
            ps.setInt(4, AppContext.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean cancelInvoice(int invoiceId) throws SQLException {
        String sql = "UPDATE invoices SET status = 'CANCELLED' WHERE invoice_id = ? AND user_id = ? "
                + "AND status IN ('DRAFT','UNPAID','PARTIALLY_PAID') AND amount_paid = 0";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, invoiceId);
            ps.setInt(2, AppContext.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean deleteInvoice(int invoiceId) throws SQLException {
        // Drafts that were never sent, and cancelled invoices, may be removed.
        // Active invoices keep their number for audit; cancel them first.
        String sql = "DELETE FROM invoices WHERE invoice_id = ? AND user_id = ? "
                + "AND status IN ('DRAFT', 'CANCELLED') AND amount_paid = 0";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, invoiceId);
            ps.setInt(2, AppContext.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    // ------------------------------------------------------------------
    // Numbering
    // ------------------------------------------------------------------

    /**
     * Generates the next invoice number for the current user, e.g. {@code INV-0007}.
     * Uses MAX over the numeric suffix so deleted invoices never cause duplicates,
     * and formats with the user's configured prefix.
     */
    public String generateInvoiceNumber(String prefix) throws SQLException {
        String safePrefix = (prefix == null || prefix.isBlank()) ? "INV" : prefix.trim().toUpperCase();
        String likePattern = safePrefix + "-%";
        String sql = """
                SELECT COALESCE(MAX(CAST(SUBSTRING_INDEX(invoice_number, '-', -1) AS UNSIGNED)), 0)
                FROM invoices WHERE user_id = ? AND invoice_number LIKE ?
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, likePattern);
            try (ResultSet rs = ps.executeQuery()) {
                int next = rs.next() ? rs.getInt(1) + 1 : 1;
                return String.format("%s-%04d", safePrefix, next);
            }
        }
    }

    // ------------------------------------------------------------------
    // Aggregates
    // ------------------------------------------------------------------

    public BigDecimal getTotalInvoiceValue() throws SQLException {
        return scalar("SELECT COALESCE(SUM(total_amount), 0) FROM invoices "
                + "WHERE user_id = ? AND status <> 'CANCELLED'", AppContext.getUserId());
    }

    public BigDecimal getTotalPaymentsReceived() throws SQLException {
        return scalar("SELECT COALESCE(SUM(amount_paid), 0) FROM invoices "
                + "WHERE user_id = ? AND status <> 'CANCELLED'", AppContext.getUserId());
    }

    public BigDecimal getTotalOutstanding() throws SQLException {
        return scalar("SELECT COALESCE(SUM(total_amount - amount_paid), 0) FROM invoices "
                + "WHERE user_id = ? AND status IN ('UNPAID','PARTIALLY_PAID')", AppContext.getUserId());
    }

    public BigDecimal getOutstandingBetween(LocalDate from, LocalDate to) throws SQLException {
        String sql = "SELECT COALESCE(SUM(total_amount - amount_paid), 0) FROM invoices "
                + "WHERE user_id = ? AND status IN ('UNPAID','PARTIALLY_PAID') AND invoice_date BETWEEN ? AND ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, from.toString());
            ps.setString(3, to.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBigDecimal(1) : BigDecimal.ZERO;
            }
        }
    }

    public BigDecimal getInvoicedBetween(LocalDate from, LocalDate to) throws SQLException {
        String sql = "SELECT COALESCE(SUM(total_amount), 0) FROM invoices "
                + "WHERE user_id = ? AND status <> 'CANCELLED' AND invoice_date BETWEEN ? AND ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, from.toString());
            ps.setString(3, to.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBigDecimal(1) : BigDecimal.ZERO;
            }
        }
    }

    /** Counts per stored status (dashboard status breakdown). */
    public java.util.Map<String, Integer> countByStatus() throws SQLException {
        java.util.Map<String, Integer> map = new java.util.LinkedHashMap<>();
        String sql = "SELECT status, COUNT(*) c FROM invoices WHERE user_id = ? GROUP BY status";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    map.put(rs.getString("status"), rs.getInt("c"));
                }
            }
        }
        return map;
    }

    public int countAll() throws SQLException {
        String sql = "SELECT COUNT(*) FROM invoices WHERE user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    @FunctionalInterface
    private interface Binder {
        void bind(PreparedStatement ps) throws SQLException;
    }

    private List<Invoice> queryList(String sql, Binder binder, boolean withItems) throws SQLException {
        List<Invoice> list = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            binder.bind(ps);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Invoice invoice = mapRow(rs);
                    if (withItems) {
                        invoice.setItems(getItemsByInvoiceId(invoice.getInvoiceId()));
                    }
                    list.add(invoice);
                }
            }
        }
        return list;
    }

    private BigDecimal scalar(String sql, int userId) throws SQLException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBigDecimal(1) : BigDecimal.ZERO;
            }
        }
    }

    private Invoice mapRow(ResultSet rs) throws SQLException {
        Invoice inv = new Invoice();
        inv.setInvoiceId(rs.getInt("invoice_id"));
        inv.setUserId(rs.getInt("user_id"));
        inv.setInvoiceNumber(rs.getString("invoice_number"));
        inv.setCustomerId(rs.getInt("customer_id"));
        inv.setCustomerName(rs.getString("customer_name"));
        inv.setCustomerEmail(rs.getString("customer_email"));
        inv.setSubtotal(rs.getBigDecimal("subtotal"));
        inv.setDiscount(rs.getBigDecimal("discount"));
        inv.setGstAmount(rs.getBigDecimal("gst_amount"));
        inv.setGstPercent(rs.getBigDecimal("gst_percent"));
        inv.setTotalAmount(rs.getBigDecimal("total_amount"));
        inv.setAmountPaid(rs.getBigDecimal("amount_paid"));
        inv.setInvoiceDate(rs.getString("invoice_date"));
        inv.setDueDate(rs.getString("due_date"));
        inv.setStatus(rs.getString("status"));
        inv.setNotes(rs.getString("notes"));
        return inv;
    }

    private void rollbackQuietly(Connection conn) {
        if (conn != null) {
            try {
                conn.rollback();
            } catch (SQLException ignored) {
                // nothing we can do
            }
        }
    }

    private void closeTransaction(Connection conn) {
        if (conn != null) {
            try {
                conn.setAutoCommit(true);
                conn.close();
            } catch (SQLException ignored) {
                // pool will discard it
            }
        }
    }
}
