package com.billbuddy.dao;

import com.billbuddy.model.Payment;
import com.billbuddy.util.AppContext;
import com.billbuddy.util.DBConnection;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * SQL for the {@code payments} table.
 *
 * <p>The payment row and the invoice {@code amount_paid}/{@code status} update
 * are written in a single transaction, so a payment can never be recorded
 * without the invoice reflecting it.</p>
 */
public class PaymentDAO {

    private static final String SELECT_BASE = """
            SELECT p.*, i.invoice_number, c.name AS customer_name
            FROM payments p
            JOIN invoices i ON p.invoice_id = i.invoice_id
            JOIN customers c ON i.customer_id = c.customer_id
            """;

    public int addPayment(Payment payment, BigDecimal newAmountPaid, String newStatus) throws SQLException {
        Connection conn = null;
        try {
            conn = DBConnection.getConnection();
            conn.setAutoCommit(false);

            String paymentSql = "INSERT INTO payments (user_id, invoice_id, amount, payment_method, "
                    + "reference_number, payment_date, notes) VALUES (?, ?, ?, ?, ?, ?, ?)";
            int paymentId;
            try (PreparedStatement ps = conn.prepareStatement(paymentSql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setInt(1, AppContext.getUserId());
                ps.setInt(2, payment.getInvoiceId());
                ps.setBigDecimal(3, payment.getAmount());
                ps.setString(4, payment.getPaymentMethod());
                ps.setString(5, payment.getReferenceNumber());
                ps.setString(6, payment.getPaymentDate());
                ps.setString(7, payment.getNotes());
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("Failed to obtain the new payment id.");
                    }
                    paymentId = keys.getInt(1);
                }
            }

            String updateSql = "UPDATE invoices SET amount_paid = ?, status = ? "
                    + "WHERE invoice_id = ? AND user_id = ?";
            try (PreparedStatement ps = conn.prepareStatement(updateSql)) {
                ps.setBigDecimal(1, newAmountPaid);
                ps.setString(2, newStatus);
                ps.setInt(3, payment.getInvoiceId());
                ps.setInt(4, AppContext.getUserId());
                ps.executeUpdate();
            }

            conn.commit();
            return paymentId;
        } catch (SQLException e) {
            rollbackQuietly(conn);
            throw e;
        } finally {
            closeTransaction(conn);
        }
    }

    public List<Payment> getPaymentsByInvoice(int invoiceId) throws SQLException {
        String sql = SELECT_BASE + "WHERE p.invoice_id = ? AND p.user_id = ? ORDER BY p.payment_date DESC, p.payment_id DESC";
        return queryList(sql, ps -> {
            ps.setInt(1, invoiceId);
            ps.setInt(2, AppContext.getUserId());
        });
    }

    public List<Payment> getAllPayments() throws SQLException {
        String sql = SELECT_BASE + "WHERE p.user_id = ? ORDER BY p.payment_date DESC, p.payment_id DESC";
        return queryList(sql, ps -> ps.setInt(1, AppContext.getUserId()));
    }

    public List<Payment> getRecentPayments(int limit) throws SQLException {
        String sql = SELECT_BASE + "WHERE p.user_id = ? ORDER BY p.payment_id DESC LIMIT ?";
        return queryList(sql, ps -> {
            ps.setInt(1, AppContext.getUserId());
            ps.setInt(2, limit);
        });
    }

    public Payment getPaymentById(int paymentId) throws SQLException {
        String sql = SELECT_BASE + "WHERE p.payment_id = ? AND p.user_id = ?";
        List<Payment> list = queryList(sql, ps -> {
            ps.setInt(1, paymentId);
            ps.setInt(2, AppContext.getUserId());
        });
        return list.isEmpty() ? null : list.get(0);
    }

    public List<Payment> search(String method, String from, String to, String search) throws SQLException {
        List<Object> params = new ArrayList<>();
        StringBuilder sql = new StringBuilder(SELECT_BASE).append("WHERE p.user_id = ? ");
        params.add(AppContext.getUserId());
        if (method != null && !method.isBlank() && !"ALL".equalsIgnoreCase(method)) {
            sql.append("AND p.payment_method = ? ");
            params.add(method.toUpperCase());
        }
        if (from != null) {
            sql.append("AND p.payment_date >= ? ");
            params.add(from);
        }
        if (to != null) {
            sql.append("AND p.payment_date <= ? ");
            params.add(to);
        }
        if (search != null && !search.isBlank()) {
            sql.append("AND (i.invoice_number LIKE ? OR c.name LIKE ? OR p.reference_number LIKE ?) ");
            String like = "%" + search + "%";
            params.add(like);
            params.add(like);
            params.add(like);
        }
        sql.append("ORDER BY p.payment_date DESC, p.payment_id DESC");
        return queryList(sql.toString(), ps -> {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
        });
    }

    public BigDecimal getTotalPaidForInvoice(int invoiceId) throws SQLException {
        String sql = "SELECT COALESCE(SUM(amount), 0) FROM payments WHERE invoice_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, invoiceId);
            ps.setInt(2, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBigDecimal(1) : BigDecimal.ZERO;
            }
        }
    }

    public BigDecimal getTotalReceived(LocalDate from, LocalDate to) throws SQLException {
        String sql = "SELECT COALESCE(SUM(amount), 0) FROM payments "
                + "WHERE user_id = ? AND payment_date BETWEEN ? AND ?";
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

    /** True if an identical payment already exists (double-click protection). */
    public boolean existsDuplicate(int invoiceId, BigDecimal amount, String paymentDate, String method) throws SQLException {
        String sql = "SELECT COUNT(*) FROM payments WHERE invoice_id = ? AND amount = ? "
                + "AND payment_date = ? AND payment_method = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, invoiceId);
            ps.setBigDecimal(2, amount);
            ps.setString(3, paymentDate);
            ps.setString(4, method);
            ps.setInt(5, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    /** Revenue by payment method for the reports page. */
    public List<Object[]> getTotalsByMethod() throws SQLException {
        List<Object[]> rows = new ArrayList<>();
        String sql = "SELECT payment_method, SUM(amount) AS total, COUNT(*) AS cnt FROM payments "
                + "WHERE user_id = ? GROUP BY payment_method ORDER BY total DESC";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new Object[]{rs.getString("payment_method"), rs.getBigDecimal("total"), rs.getInt("cnt")});
                }
            }
        }
        return rows;
    }

    /**
     * Customer-wise revenue: invoices raised and payments received per customer.
     */
    public List<Object[]> getCustomerWiseReport() throws SQLException {
        List<Object[]> rows = new ArrayList<>();
        String sql = """
                SELECT c.name,
                       COUNT(i.invoice_id) AS invoice_count,
                       COALESCE(SUM(CASE WHEN i.status <> 'CANCELLED' THEN i.total_amount ELSE 0 END), 0) AS billed,
                       COALESCE(SUM(i.amount_paid), 0) AS received,
                       COALESCE(SUM(CASE WHEN i.status IN ('UNPAID','PARTIALLY_PAID')
                                         THEN i.total_amount - i.amount_paid ELSE 0 END), 0) AS outstanding
                FROM customers c
                LEFT JOIN invoices i ON i.customer_id = c.customer_id AND i.user_id = c.user_id
                WHERE c.user_id = ?
                GROUP BY c.customer_id, c.name
                ORDER BY billed DESC
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new Object[]{
                            rs.getString("name"),
                            rs.getInt("invoice_count"),
                            rs.getBigDecimal("billed"),
                            rs.getBigDecimal("received"),
                            rs.getBigDecimal("outstanding")
                    });
                }
            }
        }
        return rows;
    }

    @FunctionalInterface
    private interface Binder {
        void bind(PreparedStatement ps) throws SQLException;
    }

    private List<Payment> queryList(String sql, Binder binder) throws SQLException {
        List<Payment> list = new ArrayList<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            binder.bind(ps);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    private Payment mapRow(ResultSet rs) throws SQLException {
        Payment p = new Payment();
        p.setPaymentId(rs.getInt("payment_id"));
        p.setUserId(rs.getInt("user_id"));
        p.setInvoiceId(rs.getInt("invoice_id"));
        p.setInvoiceNumber(rs.getString("invoice_number"));
        p.setCustomerName(rs.getString("customer_name"));
        p.setAmount(rs.getBigDecimal("amount"));
        p.setPaymentMethod(rs.getString("payment_method"));
        p.setReferenceNumber(rs.getString("reference_number"));
        p.setPaymentDate(rs.getString("payment_date"));
        p.setNotes(rs.getString("notes"));
        return p;
    }

    private void rollbackQuietly(Connection conn) {
        if (conn != null) {
            try {
                conn.rollback();
            } catch (SQLException ignored) {
                // ignore
            }
        }
    }

    private void closeTransaction(Connection conn) {
        if (conn != null) {
            try {
                conn.setAutoCommit(true);
                conn.close();
            } catch (SQLException ignored) {
                // ignore
            }
        }
    }
}
