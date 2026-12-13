package com.billbuddy.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A bill issued to a customer.
 *
 * <p>Totals are always {@link BigDecimal}. The derived {@code OVERDUE} status is
 * computed on read (due date passed while still unpaid) so that no scheduled job
 * has to mutate rows just to keep the badge correct.</p>
 */
public class Invoice {
    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_UNPAID = "UNPAID";
    public static final String STATUS_PARTIALLY_PAID = "PARTIALLY_PAID";
    public static final String STATUS_PAID = "PAID";
    public static final String STATUS_CANCELLED = "CANCELLED";
    public static final String STATUS_OVERDUE = "OVERDUE";

    private int invoiceId;
    private int userId;
    private String invoiceNumber;
    private int customerId;
    private String customerName;
    private String customerEmail;
    private BigDecimal subtotal = BigDecimal.ZERO;
    private BigDecimal discount = BigDecimal.ZERO;
    private BigDecimal gstAmount = BigDecimal.ZERO;
    private BigDecimal gstPercent = BigDecimal.ZERO;
    private BigDecimal totalAmount = BigDecimal.ZERO;
    private BigDecimal amountPaid = BigDecimal.ZERO;
    private String invoiceDate;   // "yyyy-MM-dd"
    private String dueDate;       // "yyyy-MM-dd"
    private String status = STATUS_UNPAID;
    private String notes;
    private List<InvoiceItem> items = new ArrayList<>();

    public Invoice() {
    }

    public Invoice(String invoiceNumber, int customerId, BigDecimal discount, BigDecimal gstAmount,
                   String invoiceDate, String dueDate) {
        this.invoiceNumber = invoiceNumber;
        this.customerId = customerId;
        this.discount = discount != null ? discount : BigDecimal.ZERO;
        this.gstAmount = gstAmount != null ? gstAmount : BigDecimal.ZERO;
        this.invoiceDate = invoiceDate;
        this.dueDate = dueDate;
    }

    public BigDecimal calculateSubtotal() {
        BigDecimal total = BigDecimal.ZERO;
        for (InvoiceItem item : items) {
            if (item.getSubtotal() != null) {
                total = total.add(item.getSubtotal());
            }
        }
        return total;
    }

    public BigDecimal calculateTotalAmount() {
        BigDecimal base = subtotal != null ? subtotal : calculateSubtotal();
        BigDecimal dis = discount != null ? discount : BigDecimal.ZERO;
        BigDecimal tax = gstAmount != null ? gstAmount : BigDecimal.ZERO;
        return base.subtract(dis).add(tax);
    }

    public BigDecimal getOutstandingBalance() {
        BigDecimal total = totalAmount != null ? totalAmount : BigDecimal.ZERO;
        BigDecimal paid = amountPaid != null ? amountPaid : BigDecimal.ZERO;
        BigDecimal balance = total.subtract(paid);
        return balance.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : balance;
    }

    public boolean isPaid() {
        return STATUS_PAID.equalsIgnoreCase(status);
    }

    public boolean isCancelled() {
        return STATUS_CANCELLED.equalsIgnoreCase(status);
    }

    public boolean isDraft() {
        return STATUS_DRAFT.equalsIgnoreCase(status);
    }

    /**
     * True when the invoice is still payable but its due date has already passed.
     * Used to show the derived OVERDUE badge without writing to the database.
     */
    public boolean isOverdue() {
        if (dueDate == null || isPaid() || isCancelled()) {
            return false;
        }
        try {
            return LocalDate.parse(dueDate).isBefore(LocalDate.now());
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Status shown in the UI: stored status, upgraded to OVERDUE when applicable. */
    public String getEffectiveStatus() {
        return isOverdue() ? STATUS_OVERDUE : status;
    }

    public int getInvoiceId() {
        return invoiceId;
    }

    public void setInvoiceId(int invoiceId) {
        this.invoiceId = invoiceId;
    }

    public int getUserId() {
        return userId;
    }

    public void setUserId(int userId) {
        this.userId = userId;
    }

    public String getInvoiceNumber() {
        return invoiceNumber;
    }

    public void setInvoiceNumber(String invoiceNumber) {
        this.invoiceNumber = invoiceNumber;
    }

    public int getCustomerId() {
        return customerId;
    }

    public void setCustomerId(int customerId) {
        this.customerId = customerId;
    }

    public String getCustomerName() {
        return customerName;
    }

    public void setCustomerName(String customerName) {
        this.customerName = customerName;
    }

    public String getCustomerEmail() {
        return customerEmail;
    }

    public void setCustomerEmail(String customerEmail) {
        this.customerEmail = customerEmail;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }

    public void setSubtotal(BigDecimal subtotal) {
        this.subtotal = subtotal;
    }

    public BigDecimal getDiscount() {
        return discount;
    }

    public void setDiscount(BigDecimal discount) {
        this.discount = discount;
    }

    public BigDecimal getGstAmount() {
        return gstAmount;
    }

    public void setGstAmount(BigDecimal gstAmount) {
        this.gstAmount = gstAmount;
    }

    public BigDecimal getGstPercent() {
        return gstPercent;
    }

    public void setGstPercent(BigDecimal gstPercent) {
        this.gstPercent = gstPercent;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public void setTotalAmount(BigDecimal totalAmount) {
        this.totalAmount = totalAmount;
    }

    public BigDecimal getAmountPaid() {
        return amountPaid;
    }

    public void setAmountPaid(BigDecimal amountPaid) {
        this.amountPaid = amountPaid;
    }

    public String getInvoiceDate() {
        return invoiceDate;
    }

    public void setInvoiceDate(String invoiceDate) {
        this.invoiceDate = invoiceDate;
    }

    public String getDueDate() {
        return dueDate;
    }

    public void setDueDate(String dueDate) {
        this.dueDate = dueDate;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public List<InvoiceItem> getItems() {
        return items;
    }

    public void setItems(List<InvoiceItem> items) {
        this.items = items;
    }

    public void addItem(InvoiceItem item) {
        this.items.add(item);
    }

    @Override
    public String toString() {
        return "Invoice{id=" + invoiceId + ", number=" + invoiceNumber + ", total=" + totalAmount + ", status=" + status + "}";
    }
}
