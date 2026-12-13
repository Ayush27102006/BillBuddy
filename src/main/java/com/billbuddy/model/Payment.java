package com.billbuddy.model;

import java.math.BigDecimal;

/**
 * Money received against an invoice.
 *
 * <p>Adds {@code referenceNumber} (UPI ref / cheque no.) and {@code notes}
 * on top of the original schema. {@code userId} scopes the row by account.</p>
 */
public class Payment {
    private int paymentId;
    private int userId;
    private int invoiceId;
    private String invoiceNumber;
    private String customerName;
    private BigDecimal amount;
    private String paymentMethod;
    private String referenceNumber;
    private String paymentDate;   // "yyyy-MM-dd"
    private String notes;

    public Payment() {
    }

    public Payment(int invoiceId, BigDecimal amount, String paymentMethod, String paymentDate) {
        this.invoiceId = invoiceId;
        this.amount = amount;
        this.paymentMethod = paymentMethod == null ? null : paymentMethod.toUpperCase();
        this.paymentDate = paymentDate;
    }

    public Payment(int paymentId, int invoiceId, String invoiceNumber, BigDecimal amount,
                   String paymentMethod, String paymentDate) {
        this.paymentId = paymentId;
        this.invoiceId = invoiceId;
        this.invoiceNumber = invoiceNumber;
        this.amount = amount;
        this.paymentMethod = paymentMethod == null ? null : paymentMethod.toUpperCase();
        this.paymentDate = paymentDate;
    }

    public int getPaymentId() {
        return paymentId;
    }

    public void setPaymentId(int paymentId) {
        this.paymentId = paymentId;
    }

    public int getUserId() {
        return userId;
    }

    public void setUserId(int userId) {
        this.userId = userId;
    }

    public int getInvoiceId() {
        return invoiceId;
    }

    public void setInvoiceId(int invoiceId) {
        this.invoiceId = invoiceId;
    }

    public String getInvoiceNumber() {
        return invoiceNumber;
    }

    public void setInvoiceNumber(String invoiceNumber) {
        this.invoiceNumber = invoiceNumber;
    }

    public String getCustomerName() {
        return customerName;
    }

    public void setCustomerName(String customerName) {
        this.customerName = customerName;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(String paymentMethod) {
        this.paymentMethod = paymentMethod == null ? null : paymentMethod.toUpperCase();
    }

    public String getReferenceNumber() {
        return referenceNumber;
    }

    public void setReferenceNumber(String referenceNumber) {
        this.referenceNumber = referenceNumber;
    }

    public String getPaymentDate() {
        return paymentDate;
    }

    public void setPaymentDate(String paymentDate) {
        this.paymentDate = paymentDate;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    @Override
    public String toString() {
        return "Payment{id=" + paymentId + ", invoiceId=" + invoiceId + ", amount=" + amount + ", method=" + paymentMethod + "}";
    }
}
