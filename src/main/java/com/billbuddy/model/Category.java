package com.billbuddy.model;

/**
 * An INCOME or EXPENSE category.
 *
 * <p>Adds optional presentation metadata ({@code color}, {@code icon}) used by
 * the web UI. Both are additive columns in the migration and are ignored by the
 * console application.</p>
 */
public class Category implements Comparable<Category> {
    private int categoryId;
    private int userId;
    private String categoryName;
    private String categoryType;   // INCOME or EXPENSE
    private String color;          // "#hex"
    private String icon;           // lucide icon name
    private java.math.BigDecimal totalAmount;   // computed, not a column
    private int transactionCount;               // computed, not a column

    public Category() {
    }

    public Category(String categoryName, String categoryType) {
        this.categoryName = categoryName;
        this.categoryType = categoryType.toUpperCase();
    }

    public Category(int categoryId, String categoryName, String categoryType) {
        this.categoryId = categoryId;
        this.categoryName = categoryName;
        this.categoryType = categoryType.toUpperCase();
    }

    public int getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(int categoryId) {
        this.categoryId = categoryId;
    }

    public int getUserId() {
        return userId;
    }

    public void setUserId(int userId) {
        this.userId = userId;
    }

    public String getCategoryName() {
        return categoryName;
    }

    public void setCategoryName(String categoryName) {
        this.categoryName = categoryName;
    }

    public String getCategoryType() {
        return categoryType;
    }

    public void setCategoryType(String categoryType) {
        this.categoryType = categoryType == null ? null : categoryType.toUpperCase();
    }

    public String getColor() {
        return color;
    }

    public void setColor(String color) {
        this.color = color;
    }

    public String getIcon() {
        return icon;
    }

    public void setIcon(String icon) {
        this.icon = icon;
    }

    public java.math.BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public void setTotalAmount(java.math.BigDecimal totalAmount) {
        this.totalAmount = totalAmount;
    }

    public int getTransactionCount() {
        return transactionCount;
    }

    public void setTransactionCount(int transactionCount) {
        this.transactionCount = transactionCount;
    }

    public boolean isIncomeCategory() {
        return "INCOME".equalsIgnoreCase(categoryType);
    }

    public boolean isExpenseCategory() {
        return "EXPENSE".equalsIgnoreCase(categoryType);
    }

    @Override
    public int compareTo(Category other) {
        int byType = this.categoryType.compareTo(other.categoryType);
        return byType != 0 ? byType : this.categoryName.compareToIgnoreCase(other.categoryName);
    }

    @Override
    public String toString() {
        return "Category{id=" + categoryId + ", name=" + categoryName + ", type=" + categoryType + "}";
    }
}
