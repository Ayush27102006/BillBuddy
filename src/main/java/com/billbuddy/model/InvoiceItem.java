package com.billbuddy.model;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** A single line item on an invoice. */
public class InvoiceItem {
    private int itemId;
    private int invoiceId;
    private String itemName;
    private int quantity;
    private java.math.BigDecimal unitPrice;
    private java.math.BigDecimal subtotal;

    public InvoiceItem() {
    }

    public InvoiceItem(int invoiceId, String itemName, int quantity, java.math.BigDecimal unitPrice) {
        this.invoiceId = invoiceId;
        this.itemName = itemName;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.subtotal = unitPrice.multiply(java.math.BigDecimal.valueOf(quantity));
    }

    public InvoiceItem(int itemId, int invoiceId, String itemName, int quantity,
                       java.math.BigDecimal unitPrice, java.math.BigDecimal subtotal) {
        this.itemId = itemId;
        this.invoiceId = invoiceId;
        this.itemName = itemName;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.subtotal = subtotal;
    }

    /** Recomputes {@code subtotal = quantity * unitPrice} (method overloading demo). */
    public void calculateSubtotal() {
        if (this.unitPrice == null) {
            this.subtotal = java.math.BigDecimal.ZERO.setScale(2);
            return;
        }
        this.subtotal = unitPrice.multiply(java.math.BigDecimal.valueOf(Math.max(quantity, 0)));
    }

    public int getItemId() {
        return itemId;
    }

    public void setItemId(int itemId) {
        this.itemId = itemId;
    }

    public int getInvoiceId() {
        return invoiceId;
    }

    public void setInvoiceId(int invoiceId) {
        this.invoiceId = invoiceId;
    }

    public String getItemName() {
        return itemName;
    }

    public void setItemName(String itemName) {
        this.itemName = itemName;
    }

    public int getQuantity() {
        return quantity;
    }

    public void setQuantity(int quantity) {
        this.quantity = quantity;
        calculateSubtotal();
    }

    public java.math.BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public void setUnitPrice(java.math.BigDecimal unitPrice) {
        this.unitPrice = unitPrice;
        calculateSubtotal();
    }

    public java.math.BigDecimal getSubtotal() {
        return subtotal;
    }

    public void setSubtotal(java.math.BigDecimal subtotal) {
        this.subtotal = subtotal;
    }

    @Override
    public String toString() {
        return "InvoiceItem{id=" + itemId + ", name=" + itemName + ", qty=" + quantity + ", subtotal=" + subtotal + "}";
    }
}
