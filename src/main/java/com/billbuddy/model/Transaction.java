package com.billbuddy.model;

import java.math.BigDecimal;

/**
 * A personal income or expense record (the "ledger").
 *
 * <p>Distinct from {@link Payment}: transactions are personal cash flow, while
 * payments settle business invoices. They are never mixed in reports so money
 * is never double counted.</p>
 */
public class Transaction implements Comparable<Transaction> {
    private int transactionId;
    private int userId;
    private int categoryId;
    private String categoryName;
    private String categoryColor;
    private String transactionType;   // INCOME | EXPENSE
    private BigDecimal amount;
    private String description;
    private String transactionDate;   // "yyyy-MM-dd"
    private String paymentMethod;     // CASH | UPI | CARD | DEBIT_CARD | BANK_TRANSFER
    private String notes;

    public Transaction() {
    }

    public Transaction(int categoryId, String transactionType, BigDecimal amount,
                       String description, String transactionDate) {
        this.categoryId = categoryId;
        this.transactionType = transactionType.toUpperCase();
        this.amount = amount;
        this.description = description;
        this.transactionDate = transactionDate;
    }

    public int getTransactionId() {
        return transactionId;
    }

    public void setTransactionId(int transactionId) {
        this.transactionId = transactionId;
    }

    public int getUserId() {
        return userId;
    }

    public void setUserId(int userId) {
        this.userId = userId;
    }

    public int getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(int categoryId) {
        this.categoryId = categoryId;
    }

    public String getCategoryName() {
        return categoryName;
    }

    public void setCategoryName(String categoryName) {
        this.categoryName = categoryName;
    }

    public String getCategoryColor() {
        return categoryColor;
    }

    public void setCategoryColor(String categoryColor) {
        this.categoryColor = categoryColor;
    }

    public String getTransactionType() {
        return transactionType;
    }

    public void setTransactionType(String transactionType) {
        this.transactionType = transactionType == null ? null : transactionType.toUpperCase();
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getTransactionDate() {
        return transactionDate;
    }

    public void setTransactionDate(String transactionDate) {
        this.transactionDate = transactionDate;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(String paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    /** Signed amount: positive for income, negative for expenses. */
    public BigDecimal getSignedAmount() {
        if (amount == null) {
            return BigDecimal.ZERO;
        }
        return isIncome() ? amount : amount.negate();
    }

    public boolean isIncome() {
        return "INCOME".equalsIgnoreCase(transactionType);
    }

    public boolean isExpense() {
        return "EXPENSE".equalsIgnoreCase(transactionType);
    }

    @Override
    public int compareTo(Transaction other) {
        // "yyyy-MM-dd" sorts correctly as plain text, so newest date comes first
        int byDate = other.transactionDate.compareTo(this.transactionDate);
        return byDate != 0 ? byDate : Integer.compare(other.transactionId, this.transactionId);
    }

    @Override
    public String toString() {
        return "Transaction{id=" + transactionId + ", type=" + transactionType + ", amount=" + amount + ", date=" + transactionDate + "}";
    }
}
