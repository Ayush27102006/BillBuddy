package com.billbuddy.model;

import java.math.BigDecimal;

/**
 * A recurring obligation such as rent, internet or a subscription.
 *
 * <p>The scheduler advances {@code nextDueDate} once a period has elapsed and
 * performs an idempotent "materialise" step so restarting the application never
 * floods the reminder centre with duplicates.</p>
 */
public class Bill {
    public static final String FREQ_WEEKLY = "WEEKLY";
    public static final String FREQ_MONTHLY = "MONTHLY";
    public static final String FREQ_YEARLY = "YEARLY";

    private int billId;
    private int userId;
    private String billName;
    private String category;
    private BigDecimal amount;
    private String frequency;
    private String dueDate;        // first/next due "yyyy-MM-dd"
    private String nextDueDate;    // "yyyy-MM-dd"
    private String status;         // ACTIVE | PAUSED | CANCELLED
    private String paymentMethod;
    private boolean autoGenerate;
    private String notes;
    private String lastPaidDate;
    private String createdAt;

    public Bill() {
    }

    public Bill(String billName, String category, BigDecimal amount, String frequency, String nextDueDate) {
        this.billName = billName;
        this.category = category;
        this.amount = amount;
        this.frequency = frequency;
        this.nextDueDate = nextDueDate;
        this.dueDate = nextDueDate;
        this.status = "ACTIVE";
    }

    public boolean isActive() {
        return "ACTIVE".equalsIgnoreCase(status);
    }

    public int getBillId() {
        return billId;
    }

    public void setBillId(int billId) {
        this.billId = billId;
    }

    public int getUserId() {
        return userId;
    }

    public void setUserId(int userId) {
        this.userId = userId;
    }

    public String getBillName() {
        return billName;
    }

    public void setBillName(String billName) {
        this.billName = billName;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getFrequency() {
        return frequency;
    }

    public void setFrequency(String frequency) {
        this.frequency = frequency;
    }

    public String getDueDate() {
        return dueDate;
    }

    public void setDueDate(String dueDate) {
        this.dueDate = dueDate;
    }

    public String getNextDueDate() {
        return nextDueDate;
    }

    public void setNextDueDate(String nextDueDate) {
        this.nextDueDate = nextDueDate;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(String paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public boolean isAutoGenerate() {
        return autoGenerate;
    }

    public void setAutoGenerate(boolean autoGenerate) {
        this.autoGenerate = autoGenerate;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public String getLastPaidDate() {
        return lastPaidDate;
    }

    public void setLastPaidDate(String lastPaidDate) {
        this.lastPaidDate = lastPaidDate;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    @Override
    public String toString() {
        return "Bill{id=" + billId + ", name=" + billName + ", amount=" + amount + ", freq=" + frequency + "}";
    }
}
