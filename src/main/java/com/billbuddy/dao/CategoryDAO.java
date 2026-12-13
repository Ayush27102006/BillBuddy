package com.billbuddy.dao;

import com.billbuddy.model.Category;
import com.billbuddy.util.AppContext;
import com.billbuddy.util.DBConnection;

import java.math.BigDecimal;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/**
 * SQL for the {@code categories} table. Every statement is scoped to the
 * current user through {@link AppContext}.
 */
public class CategoryDAO {

    public int addCategory(Category category) throws SQLException {
        try (Connection conn = DBConnection.getConnection()) {
            return addCategory(conn, AppContext.getUserId(), category);
        }
    }

    /**
     * Inserts a category on a caller-supplied connection. Used by registration
     * so the user row and its starter categories commit or roll back together.
     */
    public int addCategory(Connection conn, int userId, Category category) throws SQLException {
        String sql = "INSERT INTO categories (user_id, category_name, category_type, color, icon) VALUES (?, ?, ?, ?, ?)";
        DBConnection.log(sql);
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, userId);
            ps.setString(2, category.getCategoryName());
            ps.setString(3, category.getCategoryType());
            ps.setString(4, category.getColor() == null ? "#7C5CFC" : category.getColor());
            ps.setString(5, category.getIcon());
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
            return -1;
        }
    }

    public List<Category> getAllCategories() throws SQLException {
        List<Category> list = new ArrayList<>();
        String sql = "SELECT category_id, user_id, category_name, category_type, color, icon "
                + "FROM categories WHERE user_id = ? ORDER BY category_type, category_name";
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

    public List<Category> getCategoriesByType(String type) throws SQLException {
        List<Category> list = new ArrayList<>();
        String sql = "SELECT category_id, user_id, category_name, category_type, color, icon "
                + "FROM categories WHERE user_id = ? AND category_type = ? ORDER BY category_name";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, type.toUpperCase());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        }
        return list;
    }

    public Category getCategoryById(int categoryId) throws SQLException {
        String sql = "SELECT category_id, user_id, category_name, category_type, color, icon "
                + "FROM categories WHERE category_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, categoryId);
            ps.setInt(2, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapRow(rs);
                }
            }
            return null;
        }
    }

    public boolean categoryExists(String name, String type, int excludeId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM categories WHERE user_id = ? AND category_name = ? "
                + "AND category_type = ? AND category_id <> ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            ps.setString(2, name);
            ps.setString(3, type.toUpperCase());
            ps.setInt(4, excludeId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    public boolean updateCategory(Category category) throws SQLException {
        String sql = "UPDATE categories SET category_name = ?, category_type = ?, color = ?, icon = ? "
                + "WHERE category_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, category.getCategoryName());
            ps.setString(2, category.getCategoryType());
            ps.setString(3, category.getColor());
            ps.setString(4, category.getIcon());
            ps.setInt(5, category.getCategoryId());
            ps.setInt(6, AppContext.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean deleteCategory(int categoryId) throws SQLException {
        String sql = "DELETE FROM categories WHERE category_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, categoryId);
            ps.setInt(2, AppContext.getUserId());
            return ps.executeUpdate() > 0;
        }
    }

    public boolean isUsedByTransaction(int categoryId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM transactions WHERE category_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, categoryId);
            ps.setInt(2, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    /**
     * Categories with their usage statistics, used by the Categories page.
     * A single LEFT JOIN + GROUP BY avoids an N+1 query per category.
     */
    public List<Category> getCategoriesWithStats() throws SQLException {
        List<Category> list = new ArrayList<>();
        String sql = """
                SELECT c.category_id, c.user_id, c.category_name, c.category_type, c.color, c.icon,
                       COALESCE(SUM(t.amount), 0) AS total_amount,
                       COUNT(t.transaction_id)    AS transaction_count
                FROM categories c
                LEFT JOIN transactions t
                       ON t.category_id = c.category_id AND t.user_id = c.user_id
                WHERE c.user_id = ?
                GROUP BY c.category_id, c.user_id, c.category_name, c.category_type, c.color, c.icon
                ORDER BY c.category_type, total_amount DESC, c.category_name
                """;
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Category category = mapRow(rs);
                    category.setTotalAmount(rs.getBigDecimal("total_amount"));
                    category.setTransactionCount(rs.getInt("transaction_count"));
                    list.add(category);
                }
            }
        }
        return list;
    }

    /** Category is in use if any transaction references it. */
    public int countUsage(int categoryId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM transactions WHERE category_id = ? AND user_id = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, categoryId);
            ps.setInt(2, AppContext.getUserId());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    private Category mapRow(ResultSet rs) throws SQLException {
        Category c = new Category();
        c.setCategoryId(rs.getInt("category_id"));
        c.setUserId(rs.getInt("user_id"));
        c.setCategoryName(rs.getString("category_name"));
        c.setCategoryType(rs.getString("category_type"));
        c.setColor(rs.getString("color"));
        c.setIcon(rs.getString("icon"));
        c.setTotalAmount(BigDecimal.ZERO);
        return c;
    }
}
