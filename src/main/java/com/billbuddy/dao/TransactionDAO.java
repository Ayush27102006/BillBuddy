package com.billbuddy.dao;

import com.billbuddy.model.Transaction;
import com.billbuddy.util.AppContext;
import com.billbuddy.util.DBConnection;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * SQL for the {@code transactions} ledger (personal income and expenses).
 *
 * <p>All queries are scoped by {@code user_id}. Aggregation is done in SQL
 * (SUM/GROUP BY) rather than in Java so reports stay correct for large data
 * sets.</p>
 */
public class TransactionDAO {

    private static final String SELECT_BASE = """
            SELECT t.transaction_id, t.user_id, t.category_id, t.transaction_type, t.amount,
                   t.description, t.transaction_date, t.payment_method, t.notes,
                   c.category_name, c.color AS category_color
            FROM transactions t
            JOIN categories c ON t.category_id = c.category_id
            """;

    public int addTransaction(Transaction transaction) throws SQLException {
        String sql = "INSERT INTO transactions (user_id, category_id, transaction_type, amount, description, "
                + "transaction_date, payment_method, notes) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        DBConnection.log(sql);
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, AppContext.getUserId());
            ps.setInt(2, transaction.getCategoryId());
            ps.setString(3, transaction.getTransactionType());
            ps.setBigDecimal(4, transaction.getAmount());
            ps.setString(5, transaction.getDescription());
            ps.setString(6, transaction.getTransactionDate());
            ps.setString(7, transaction.getPaymentMethod());
            ps.setString(8, transaction.getNotes());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
            return -1;
        }
    }

    public List<Transaction> getAllTransactions() throws SQLException {
        String sql = SELECT_BASE + "WHERE t.user_id = ? ORDER BY t.transaction_date DESC, t.transaction_id DESC";
        return queryList(sql, ps -> ps.setInt(1, AppContext.getUserId()));
    }

    public List<Transaction> getTransactionsByType(String type) throws SQLException {
        String sql = SELECT_BASE + "WHERE t.user_id = ? AND t.transaction_type = ? "
                + "ORDER BY t.transaction_date DESC, t.transaction_id DESC";
        return queryList(sql, ps -> {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, type.toUpperCase());
        });
    }

    public List<Transaction> getTransactionsByCategory(String type, int categoryId) throws SQLException {
        String sql = SELECT_BASE + "WHERE t.user_id = ? AND t.transaction_type = ? AND t.category_id = ? "
                + "ORDER BY t.transaction_date DESC";
        return queryList(sql, ps -> {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, type.toUpperCase());
            ps.setInt(3, categoryId);
        });
    }

    public List<Transaction> getTransactionsByDateRange(String type, String from, String to) throws SQLException {
        String sql = SELECT_BASE + "WHERE t.user_id = ? AND t.transaction_type = ? "
                + "AND t.transaction_date BETWEEN ? AND ? ORDER BY t.transaction_date DESC";
        return queryList(sql, ps -> {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, type.toUpperCase());
            ps.setString(3, from);
            ps.setString(4, to);
        });
    }

    /** Both types in a date range, newest first (Transaction History page). */
    public List<Transaction> getHistory(String from, String to) throws SQLException {
        String sql = SELECT_BASE + "WHERE t.user_id = ? AND t.transaction_date BETWEEN ? AND ? "
                + "ORDER BY t.transaction_date DESC, t.transaction_id DESC";
        return queryList(sql, ps -> {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, from);
            ps.setString(3, to);
        });
    }

    public List<Transaction> getTransactionsByMonth(String type, int year, int month) throws SQLException {
        String sql = SELECT_BASE + "WHERE t.user_id = ? AND t.transaction_type = ? "
                + "AND YEAR(t.transaction_date) = ? AND MONTH(t.transaction_date) = ? "
                + "ORDER BY t.transaction_date DESC";
        return queryList(sql, ps -> {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, type.toUpperCase());
            ps.setInt(3, year);
            ps.setInt(4, month);
        });
    }

    /** Recent N transactions across both types (dashboard). */
    public List<Transaction> getRecentTransactions(int limit) throws SQLException {
        String sql = SELECT_BASE + "WHERE t.user_id = ? ORDER BY t.transaction_date DESC, t.transaction_id DESC LIMIT ?";
        return queryList(sql, ps -> {
            ps.setInt(1, AppContext.getUserId());
            ps.setInt(2, limit);
        });
    }

    /**
     * Advanced filter used by the Transaction History page: type, category,
     * date range, amount range, free-text search, sorting and pagination.
     * Built dynamically but every value is bound through a placeholder.
     */
    public List<Transaction> search(TransactionFilter filter) throws SQLException {
        List<Object> params = new ArrayList<>();
        StringBuilder sql = new StringBuilder(SELECT_BASE).append("WHERE t.user_id = ? ");
        params.add(AppContext.getUserId());
        appendFilters(sql, params, filter);
        sql.append(sortClause(filter.sort(), filter.dir()));
        sql.append(" LIMIT ? OFFSET ?");
        params.add(filter.limit());
        params.add(filter.offset());

        return queryList(sql.toString(), ps -> {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
        });
    }

    /** Number of rows matching the same filter (for pagination controls). */
    public int count(TransactionFilter filter) throws SQLException {
        List<Object> params = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT COUNT(*) FROM transactions t JOIN categories c ON t.category_id = c.category_id WHERE t.user_id = ? ");
        params.add(AppContext.getUserId());
        appendFilters(sql, params, filter);
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    /**
     * Aggregate totals for the whole filtered result set (not just one page).
     * Used by the ledger KPI strip so "Total income" never changes when the
     * user turns a page.
     */
    public Map<String, Object> totals(TransactionFilter filter) throws SQLException {
        List<Object> params = new ArrayList<>();
        StringBuilder sql = new StringBuilder(
                "SELECT COALESCE(SUM(t.amount), 0) AS total, "
                + "COALESCE(SUM(CASE WHEN t.transaction_type = 'INCOME' THEN t.amount ELSE 0 END), 0) AS income, "
                + "COALESCE(SUM(CASE WHEN t.transaction_type = 'EXPENSE' THEN t.amount ELSE 0 END), 0) AS expense "
                + "FROM transactions t JOIN categories c ON t.category_id = c.category_id WHERE t.user_id = ? ");
        params.add(AppContext.getUserId());
        appendFilters(sql, params, filter);

        Map<String, Object> values = new LinkedHashMap<>();
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    values.put("total", rs.getBigDecimal("total"));
                    values.put("income", rs.getBigDecimal("income"));
                    values.put("expense", rs.getBigDecimal("expense"));
                }
            }
        }

        // Which category received the most money in this filtered period?
        StringBuilder top = new StringBuilder(
                "SELECT c.category_name, SUM(t.amount) AS amount FROM transactions t "
                + "JOIN categories c ON t.category_id = c.category_id WHERE t.user_id = ? ");
        appendFilters(top, new ArrayList<>(), filter);
        top.append("GROUP BY c.category_id, c.category_name ORDER BY amount DESC LIMIT 1");
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(top.toString())) {
            ps.setInt(1, AppContext.getUserId());
            for (int i = 1; i < params.size(); i++) {
                ps.setObject(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    values.put("topCategory", rs.getString("category_name"));
                    values.put("topAmount", rs.getBigDecimal("amount"));
                } else {
                    values.put("topCategory", null);
                    values.put("topAmount", BigDecimal.ZERO);
                }
            }
        }
        return values;
    }

    /** Shared WHERE fragment for search/count/totals — one source of truth. */
    private void appendFilters(StringBuilder sql, List<Object> params, TransactionFilter filter) {
        if (filter.type() != null && !filter.type().isBlank()) {
            sql.append("AND t.transaction_type = ? ");
            params.add(filter.type().toUpperCase());
        }
        if (filter.categoryId() != null && filter.categoryId() > 0) {
            sql.append("AND t.category_id = ? ");
            params.add(filter.categoryId());
        }
        if (filter.from() != null) {
            sql.append("AND t.transaction_date >= ? ");
            params.add(filter.from());
        }
        if (filter.to() != null) {
            sql.append("AND t.transaction_date <= ? ");
            params.add(filter.to());
        }
        if (filter.minAmount() != null) {
            sql.append("AND t.amount >= ? ");
            params.add(filter.minAmount());
        }
        if (filter.maxAmount() != null) {
            sql.append("AND t.amount <= ? ");
            params.add(filter.maxAmount());
        }
        if (filter.search() != null && !filter.search().isBlank()) {
            sql.append("AND (t.description LIKE ? OR c.category_name LIKE ? OR t.notes LIKE ?) ");
            String like = "%" + filter.search() + "%";
            params.add(like);
            params.add(like);
            params.add(like);
        }
    }

    /** Whitelisted ORDER BY to prevent SQL injection through the sort parameter. */
    private String sortClause(String sort, String dir) {
        String column = switch (sort == null ? "date" : sort.toLowerCase()) {
            case "amount" -> "t.amount";
            case "category" -> "c.category_name";
            case "type" -> "t.transaction_type";
            case "description" -> "t.description";
            default -> "t.transaction_date";
        };
        String direction = "asc".equalsIgnoreCase(dir) ? "ASC" : "DESC";
        return "ORDER BY " + column + " " + direction + ", t.transaction_id DESC";
    }

    public Transaction getTransactionById(int transactionId) throws SQLException {
        String sql = SELECT_BASE + "WHERE t.transaction_id = ? AND t.user_id = ?";
        List<Transaction> list = queryList(sql, ps -> {
            ps.setInt(1, transactionId);
            ps.setInt(2, AppContext.getUserId());
        });
        return list.isEmpty() ? null : list.get(0);
    }

    public BigDecimal getTotalByType(String type) throws SQLException {
        return scalar("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE user_id = ? AND transaction_type = ?",
                ps -> {
                    ps.setInt(1, AppContext.getUserId());
                    ps.setString(2, type.toUpperCase());
                });
    }

    public BigDecimal getTotalByTypeAndRange(String type, LocalDate from, LocalDate to) throws SQLException {
        return scalar("SELECT COALESCE(SUM(amount), 0) FROM transactions "
                        + "WHERE user_id = ? AND transaction_type = ? AND transaction_date BETWEEN ? AND ?",
                ps -> {
                    ps.setInt(1, AppContext.getUserId());
                    ps.setString(2, type.toUpperCase());
                    ps.setString(3, from.toString());
                    ps.setString(4, to.toString());
                });
    }

    public BigDecimal getTotalByTypeAndMonth(String type, int year, int month) throws SQLException {
        return scalar("SELECT COALESCE(SUM(amount), 0) FROM transactions "
                        + "WHERE user_id = ? AND transaction_type = ? "
                        + "AND YEAR(transaction_date) = ? AND MONTH(transaction_date) = ?",
                ps -> {
                    ps.setInt(1, AppContext.getUserId());
                    ps.setString(2, type.toUpperCase());
                    ps.setInt(3, year);
                    ps.setInt(4, month);
                });
    }

    public boolean updateTransaction(Transaction transaction) throws SQLException {
        String sql = "UPDATE transactions SET category_id = ?, amount = ?, description = ?, "
                + "transaction_date = ?, payment_method = ?, notes = ? "
                + "WHERE transaction_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, transaction.getCategoryId());
            ps.setBigDecimal(2, transaction.getAmount());
            ps.setString(3, transaction.getDescription());
            ps.setString(4, transaction.getTransactionDate());
            ps.setString(5, transaction.getPaymentMethod());
            ps.setString(6, transaction.getNotes());
            ps.setInt(7, transaction.getTransactionId());
            ps.setInt(8, AppContext.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean deleteTransaction(int transactionId) throws SQLException {
        String sql = "DELETE FROM transactions WHERE transaction_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, transactionId);
            ps.setInt(2, AppContext.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    /** Category-wise totals for pie/doughnut charts. */
    public List<Object[]> getCategoryWiseSummary(String type) throws SQLException {
        List<Object[]> results = new ArrayList<>();
        String sql = """
                SELECT c.category_name, c.color, SUM(t.amount) AS total, COUNT(*) AS cnt
                FROM transactions t JOIN categories c ON t.category_id = c.category_id
                WHERE t.user_id = ? AND t.transaction_type = ?
                GROUP BY c.category_id, c.category_name, c.color
                ORDER BY total DESC
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, type.toUpperCase());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    results.add(new Object[]{
                            rs.getString("category_name"),
                            rs.getBigDecimal("total"),
                            rs.getInt("cnt"),
                            rs.getString("color")
                    });
                }
            }
        }
        return results;
    }

    /**
     * Month-by-month totals for one year, returned as an ordered map so the
     * dashboard cash-flow chart can plot every month including empty ones.
     */
    public Map<String, BigDecimal[]> getMonthlyTotals(int year) throws SQLException {
        Map<String, BigDecimal[]> result = new LinkedHashMap<>();
        for (int m = 1; m <= 12; m++) {
            result.put(String.format("%02d", m), new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
        }
        String sql = """
                SELECT MONTH(transaction_date) AS m, transaction_type, SUM(amount) AS total
                FROM transactions
                WHERE user_id = ? AND YEAR(transaction_date) = ?
                GROUP BY MONTH(transaction_date), transaction_type
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            ps.setInt(2, year);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String key = String.format("%02d", rs.getInt("m"));
                    BigDecimal[] slot = result.get(key);
                    if (slot != null) {
                        if ("INCOME".equalsIgnoreCase(rs.getString("transaction_type"))) {
                            slot[0] = rs.getBigDecimal("total");
                        } else {
                            slot[1] = rs.getBigDecimal("total");
                        }
                    }
                }
            }
        }
        return result;
    }

    /** Daily totals between two dates (daily report / cash flow). */
    public Map<String, BigDecimal[]> getDailyTotals(LocalDate from, LocalDate to) throws SQLException {
        Map<String, BigDecimal[]> result = new LinkedHashMap<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            result.put(d.toString(), new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
        }
        String sql = """
                SELECT transaction_date, transaction_type, SUM(amount) AS total
                FROM transactions
                WHERE user_id = ? AND transaction_date BETWEEN ? AND ?
                GROUP BY transaction_date, transaction_type
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, from.toString());
            ps.setString(3, to.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String key = rs.getString("transaction_date");
                    BigDecimal[] slot = result.get(key);
                    if (slot != null) {
                        if ("INCOME".equalsIgnoreCase(rs.getString("transaction_type"))) {
                            slot[0] = rs.getBigDecimal("total");
                        } else {
                            slot[1] = rs.getBigDecimal("total");
                        }
                    }
                }
            }
        }
        return result;
    }

    /** Distinct payment methods actually used (filter dropdowns). */
    public List<String> distinctPaymentMethods() throws SQLException {
        List<String> methods = new ArrayList<>();
        String sql = "SELECT DISTINCT payment_method FROM transactions "
                + "WHERE user_id = ? AND payment_method IS NOT NULL ORDER BY payment_method";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    methods.add(rs.getString(1));
                }
            }
        }
        return methods;
    }

    // ------------------------------------------------------------------
    // Shared helpers
    // ------------------------------------------------------------------

    /** Functional interface so callers can bind parameters without duplication. */
    @FunctionalInterface
    private interface Binder {
        void bind(PreparedStatement ps) throws SQLException;
    }

    private List<Transaction> queryList(String sql, Binder binder) throws SQLException {
        List<Transaction> list = new ArrayList<>();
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

    private BigDecimal scalar(String sql, Binder binder) throws SQLException {
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            binder.bind(ps);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    BigDecimal value = rs.getBigDecimal(1);
                    return value == null ? BigDecimal.ZERO : value;
                }
            }
        }
        return BigDecimal.ZERO;
    }

    private Transaction mapRow(ResultSet rs) throws SQLException {
        Transaction t = new Transaction();
        t.setTransactionId(rs.getInt("transaction_id"));
        t.setUserId(rs.getInt("user_id"));
        t.setCategoryId(rs.getInt("category_id"));
        t.setCategoryName(rs.getString("category_name"));
        t.setCategoryColor(rs.getString("category_color"));
        t.setTransactionType(rs.getString("transaction_type"));
        t.setAmount(rs.getBigDecimal("amount"));
        t.setDescription(rs.getString("description"));
        t.setTransactionDate(rs.getString("transaction_date"));
        t.setPaymentMethod(rs.getString("payment_method"));
        t.setNotes(rs.getString("notes"));
        return t;
    }

    /** Immutable filter object (Java record) for the transaction search. */
    public record TransactionFilter(
            String type,
            Integer categoryId,
            String from,
            String to,
            BigDecimal minAmount,
            BigDecimal maxAmount,
            String search,
            String sort,
            String dir,
            int limit,
            int offset
    ) {
        public static TransactionFilter empty() {
            return new TransactionFilter(null, null, null, null, null, null, null, "date", "desc", 50, 0);
        }
    }
}
