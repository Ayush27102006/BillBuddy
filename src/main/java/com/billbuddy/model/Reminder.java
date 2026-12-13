package com.billbuddy.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * An in-app notification (upcoming due date, overdue invoice, bill paid...).
 *
 * <p>Mirrors the existing {@code reminders} table, extended with
 * {@code title}/{@code message}/{@code read_at}/{@code link} so the website can
 * render a real notification centre while the table stays FK-linked to a bill
 * or invoice.</p>
 */
public class Reminder {
    public static final String TYPE_INVOICE_DUE = "INVOICE_DUE";
    public static final String TYPE_INVOICE_OVERDUE = "INVOICE_OVERDUE";
    public static final String TYPE_BILL_DUE = "BILL_DUE";
    public static final String TYPE_PAYMENT = "PAYMENT";

    private int reminderId;
    private int userId;
    private Integer billId;
    private Integer invoiceId;
    private String reminderDate;   // "yyyy-MM-dd"
    private String reminderType;
    private String reminderStatus; // PENDING | SENT | READ
    private String sentAt;
    private String readAt;
    private String title;
    private String message;
    private String link;
    private BigDecimal amount;

    public Reminder() {
    }

    public Reminder(String reminderType, String reminderDate, String title, String message) {
        this.reminderType = reminderType;
        this.reminderDate = reminderDate;
        this.title = title;
        this.message = message;
        this.reminderStatus = "PENDING";
    }

    public boolean isRead() {
        return readAt != null;
    }

    /** True when the reminder date is today or in the past. */
    public boolean isDue() {
        if (reminderDate == null) {
            return false;
        }
        try {
            return !LocalDate.parse(reminderDate).isAfter(LocalDate.now());
        } catch (RuntimeException e) {
            return false;
        }
    }

    public int getReminderId() {
        return reminderId;
    }

    public void setReminderId(int reminderId) {
        this.reminderId = reminderId;
    }

    public int getUserId() {
        return userId;
    }

    public void setUserId(int userId) {
        this.userId = userId;
    }

    public Integer getBillId() {
        return billId;
    }

    public void setBillId(Integer billId) {
        this.billId = billId;
    }

    public Integer getInvoiceId() {
        return invoiceId;
    }

    public void setInvoiceId(Integer invoiceId) {
        this.invoiceId = invoiceId;
    }

    public String getReminderDate() {
        return reminderDate;
    }

    public void setReminderDate(String reminderDate) {
        this.reminderDate = reminderDate;
    }

    public String getReminderType() {
        return reminderType;
    }

    public void setReminderType(String reminderType) {
        this.reminderType = reminderType;
    }

    public String getReminderStatus() {
        return reminderStatus;
    }

    public void setReminderStatus(String reminderStatus) {
        this.reminderStatus = reminderStatus;
    }

    public String getSentAt() {
        return sentAt;
    }

    public void setSentAt(String sentAt) {
        this.sentAt = sentAt;
    }

    public String getReadAt() {
        return readAt;
    }

    public void setReadAt(String readAt) {
        this.readAt = readAt;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getLink() {
        return link;
    }

    public void setLink(String link) {
        this.link = link;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    @Override
    public String toString() {
        return "Reminder{id=" + reminderId + ", type=" + reminderType + ", title=" + title + "}";
    }
}
