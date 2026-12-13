package com.billbuddy.dao;

import com.billbuddy.util.AppContext;
import com.billbuddy.util.DBConnection;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Read-only aggregate queries that power the dashboard and reports.
 *
 * <p>Kept separate from the CRUD DAOs so the "one concern per class" rule holds:
 * everything here is a {@code SELECT … SUM/GROUP BY}. Personal ledger amounts
 * and invoice payments are always aggregated separately, so invoice revenue is
 * never double counted as personal income.</p>
 */
public class DashboardDAO {

    public BigDecimal totalIncome(LocalDate from, LocalDate to) throws SQLException {
        return sum("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE user_id = ? "
                + "AND transaction_type = 'INCOME' AND transaction_date BETWEEN ? AND ?", from, to);
    }

    public BigDecimal totalExpense(LocalDate from, LocalDate to) throws SQLException {
        return sum("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE user_id = ? "
                + "AND transaction_type = 'EXPENSE' AND transaction_date BETWEEN ? AND ?", from, to);
    }

    public BigDecimal invoicePaymentsBetween(LocalDate from, LocalDate to) throws SQLException {
        return sum("SELECT COALESCE(SUM(amount), 0) FROM payments WHERE user_id = ? "
                + "AND payment_date BETWEEN ? AND ?", from, to);
    }

    public BigDecimal outstandingTotal() throws SQLException {
        String sql = "SELECT COALESCE(SUM(total_amount - amount_paid), 0) FROM invoices "
                + "WHERE user_id = ? AND status IN ('UNPAID','PARTIALLY_PAID')";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBigDecimal(1) : BigDecimal.ZERO;
            }
        }
    }

    /** Income grouped by day for a sparkline / line chart. */
    public List<Object[]> dailySeries(LocalDate from, LocalDate to, String type) throws SQLException {
        List<Object[]> rows = new ArrayList<>();
        String sql = """
                SELECT transaction_date, SUM(amount) AS total
                FROM transactions
                WHERE user_id = ? AND transaction_type = ? AND transaction_date BETWEEN ? AND ?
                GROUP BY transaction_date ORDER BY transaction_date
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, type);
            ps.setString(3, from.toString());
            ps.setString(4, to.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new Object[]{rs.getString("transaction_date"), rs.getBigDecimal("total")});
                }
            }
        }
        return rows;
    }

    /** Expense breakdown by category for a date range (doughnut chart). */
    public List<Object[]> expenseByCategory(LocalDate from, LocalDate to) throws SQLException {
        return categoryTotals("EXPENSE", from, to);
    }

    /** Category totals for any type within a date range: {name, color, total}. */
    public List<Object[]> categoryTotals(String type, LocalDate from, LocalDate to) throws SQLException {
        List<Object[]> rows = new ArrayList<>();
        String sql = """
                SELECT c.category_name, COALESCE(c.color, '#7C5CFC') AS color, SUM(t.amount) AS total
                FROM transactions t JOIN categories c ON t.category_id = c.category_id
                WHERE t.user_id = ? AND t.transaction_type = ?
                  AND t.transaction_date BETWEEN ? AND ?
                GROUP BY c.category_id, c.category_name, c.color
                ORDER BY total DESC
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, type);
            ps.setString(3, from.toString());
            ps.setString(4, to.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new Object[]{rs.getString("category_name"), rs.getString("color"), rs.getBigDecimal("total")});
                }
            }
        }
        return rows;
    }

    /** Count of invoices per status (chip row on the dashboard). */
    public int countInvoices(String whereClause) throws SQLException {
        String sql = "SELECT COUNT(*) FROM invoices WHERE user_id = ? AND " + whereClause;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    public int countCustomers() throws SQLException {
        String sql = "SELECT COUNT(*) FROM customers WHERE user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    public int countTransactions() throws SQLException {
        String sql = "SELECT COUNT(*) FROM transactions WHERE user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    private BigDecimal sum(String sql, LocalDate from, LocalDate to) throws SQLException {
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
}
