package com.billbuddy.model;

/**
 * A customer that invoices are raised for.
 *
 * <p>Inheritance: extends {@link Person}. {@code userId} scopes every customer
 * to the signed-in account so two users never see each other's data.</p>
 */
public class Customer extends Person implements Comparable<Customer> {
    private int customerId;
    private int userId;
    private String phone;
    private String address;
    private String createdAt;
    private int invoiceCount;                       // computed
    private java.math.BigDecimal outstanding = java.math.BigDecimal.ZERO;   // computed

    public Customer() {
    }

    public Customer(String name, String email, String phone, String address) {
        super(name, email);
        this.phone = phone;
        this.address = address;
    }

    public Customer(int customerId, String name, String email, String phone, String address) {
        super(name, email);
        this.customerId = customerId;
        this.phone = phone;
        this.address = address;
    }

    public int getCustomerId() {
        return customerId;
    }

    public void setCustomerId(int customerId) {
        this.customerId = customerId;
    }

    public int getUserId() {
        return userId;
    }

    public void setUserId(int userId) {
        this.userId = userId;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public int getInvoiceCount() {
        return invoiceCount;
    }

    public void setInvoiceCount(int invoiceCount) {
        this.invoiceCount = invoiceCount;
    }

    public java.math.BigDecimal getOutstanding() {
        return outstanding;
    }

    public void setOutstanding(java.math.BigDecimal outstanding) {
        this.outstanding = outstanding;
    }

    @Override
    public int compareTo(Customer other) {
        return this.name.compareToIgnoreCase(other.name);
    }

    @Override
    public String toString() {
        return "Customer{id=" + customerId + ", name=" + name + ", email=" + email + ", phone=" + phone + "}";
    }
}
