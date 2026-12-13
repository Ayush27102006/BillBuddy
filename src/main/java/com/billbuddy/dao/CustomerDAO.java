package com.billbuddy.dao;

import com.billbuddy.model.Customer;
import com.billbuddy.util.AppContext;
import com.billbuddy.util.DBConnection;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/** SQL for the {@code customers} table, scoped to the current user. */
public class CustomerDAO {

    private static final String COLUMNS = "customer_id, user_id, name, email, phone, address, created_at";

    public int addCustomer(Customer customer) throws SQLException {
        String sql = "INSERT INTO customers (user_id, name, email, phone, address) VALUES (?, ?, ?, ?, ?)";
        DBConnection.log(sql);
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, customer.getName());
            ps.setString(3, customer.getEmail());
            ps.setString(4, customer.getPhone());
            ps.setString(5, customer.getAddress());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
            return -1;
        }
    }

    public List<Customer> getAllCustomers() throws SQLException {
        List<Customer> list = new ArrayList<>();
        String sql = "SELECT " + COLUMNS + " FROM customers WHERE user_id = ? ORDER BY name";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    public Customer getCustomerById(int customerId) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM customers WHERE customer_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, customerId);
            ps.setInt(2, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapRow(rs);
                }
            }
            return null;
        }
    }

    public List<Customer> searchByName(String name) throws SQLException {
        List<Customer> list = new ArrayList<>();
        String sql = "SELECT " + COLUMNS + " FROM customers WHERE user_id = ? "
                + "AND (name LIKE ? OR email LIKE ? OR phone LIKE ?) ORDER BY name";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            String like = "%" + name + "%";
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, like);
            ps.setString(3, like);
            ps.setString(4, like);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    public boolean emailExists(String email, int excludeCustomerId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM customers WHERE user_id = ? AND LOWER(email) = LOWER(?) AND customer_id <> ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, email);
            ps.setInt(3, excludeCustomerId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    public boolean updateCustomer(Customer customer) throws SQLException {
        String sql = "UPDATE customers SET name = ?, email = ?, phone = ?, address = ? "
                + "WHERE customer_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, customer.getName());
            ps.setString(2, customer.getEmail());
            ps.setString(3, customer.getPhone());
            ps.setString(4, customer.getAddress());
            ps.setInt(5, customer.getCustomerId());
            ps.setInt(6, AppContext.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean deleteCustomer(int customerId) throws SQLException {
        String sql = "DELETE FROM customers WHERE customer_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, customerId);
            ps.setInt(2, AppContext.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean hasInvoices(int customerId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM invoices WHERE customer_id = ? AND user_id = ? "
                + "AND status <> 'CANCELLED'";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, customerId);
            ps.setInt(2, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    /** Invoice count + lifetime billed/received totals for the customer profile page. */
    public int[] getInvoiceStats(int customerId) throws SQLException {
        String sql = """
                SELECT COUNT(*) AS invoice_count,
                       COALESCE(SUM(CASE WHEN status <> 'CANCELLED' THEN total_amount ELSE 0 END), 0) AS billed,
                       COALESCE(SUM(amount_paid), 0) AS received
                FROM invoices WHERE customer_id = ? AND user_id = ?
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, customerId);
            ps.setInt(2, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new int[]{rs.getInt("invoice_count")};
                }
            }
        }
        return new int[]{0};
    }

    /** Outstanding balance across all non-cancelled invoices for one customer. */
    public java.math.BigDecimal getOutstandingBalance(int customerId) throws SQLException {
        String sql = """
                SELECT COALESCE(SUM(total_amount - amount_paid), 0)
                FROM invoices
                WHERE customer_id = ? AND user_id = ? AND status IN ('UNPAID','PARTIALLY_PAID')
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, customerId);
            ps.setInt(2, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getBigDecimal(1) : java.math.BigDecimal.ZERO;
            }
        }
    }

    /** All customers with rolled-up billing figures (single query, no N+1). */
    public List<Customer> getCustomersWithStats() throws SQLException {
        List<Customer> list = new ArrayList<>();
        String sql = """
                SELECT c.customer_id, c.user_id, c.name, c.email, c.phone, c.address, c.created_at,
                       COUNT(i.invoice_id) AS invoice_count,
                       COALESCE(SUM(CASE WHEN i.status IN ('UNPAID','PARTIALLY_PAID')
                                         THEN i.total_amount - i.amount_paid ELSE 0 END), 0) AS outstanding
                FROM customers c
                LEFT JOIN invoices i ON i.customer_id = c.customer_id AND i.user_id = c.user_id
                WHERE c.user_id = ?
                GROUP BY c.customer_id, c.user_id, c.name, c.email, c.phone, c.address, c.created_at
                ORDER BY c.name
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Customer c = mapRow(rs);
                    c.setInvoiceCount(rs.getInt("invoice_count"));
                    c.setOutstanding(rs.getBigDecimal("outstanding"));
                    list.add(c);
                }
            }
        }
        return list;
    }

    private Customer mapRow(ResultSet rs) throws SQLException {
        Customer c = new Customer();
        c.setCustomerId(rs.getInt("customer_id"));
        c.setUserId(rs.getInt("user_id"));
        c.setName(rs.getString("name"));
        c.setEmail(rs.getString("email"));
        c.setPhone(rs.getString("phone"));
        c.setAddress(rs.getString("address"));
        try {
            Date created = rs.getDate("created_at");
            c.setCreatedAt(created == null ? null : created.toString());
        } catch (SQLException ignored) {
            // created_at not selected
        }
        return c;
    }
}
