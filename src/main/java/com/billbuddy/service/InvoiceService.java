package com.billbuddy.service;

import com.billbuddy.dao.CustomerDAO;
import com.billbuddy.dao.InvoiceDAO;
import com.billbuddy.dao.PaymentDAO;
import com.billbuddy.exception.BusinessException;
import com.billbuddy.exception.NotFoundException;
import com.billbuddy.model.Invoice;
import com.billbuddy.model.InvoiceItem;
import com.billbuddy.util.DBConnection;
import com.billbuddy.util.InputValidator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Business rules for invoices.
 *
 * <p>Money maths is done with {@link BigDecimal} and an explicit
 * {@code RoundingMode.HALF_UP} so invoice totals are reproducible to the paisa.</p>
 */
public class InvoiceService {

    private final InvoiceDAO invoiceDAO = new InvoiceDAO();
    private final CustomerDAO customerDAO = new CustomerDAO();
    private final PaymentDAO paymentDAO = new PaymentDAO();

    // ------------------------------------------------------------------
    // Create
    // ------------------------------------------------------------------

    /** Original console signature: exact GST amount supplied by the user. */
    public int createInvoice(int customerId, List<InvoiceItem> items, BigDecimal discount, BigDecimal gstAmount,
                             String invoiceDate, String dueDate) throws SQLException {
        return buildAndSave(customerId, items, discount, null, gstAmount, invoiceDate, dueDate, null, "UNPAID", "INV");
    }

    /**
     * Website signature: GST supplied as a percentage, computed against the
     * discounted subtotal. Passing {@code gstPercent = null} means "use the
     * explicit gstAmount".
     */
    public int createInvoice(int customerId, List<InvoiceItem> items, BigDecimal discount, BigDecimal gstPercent,
                             BigDecimal gstAmount, String invoiceDate, String dueDate, String notes, String status,
                             String prefix) throws SQLException {
        return buildAndSave(customerId, items, discount, gstPercent, gstAmount, invoiceDate, dueDate, notes, status, prefix);
    }

    private int buildAndSave(int customerId, List<InvoiceItem> items, BigDecimal discount, BigDecimal gstPercent,
                             BigDecimal gstAmount, String invoiceDate, String dueDate, String notes,
                             String status, String prefix) throws SQLException {
        if (customerDAO.getCustomerById(customerId) == null) {
            throw new NotFoundException("Customer " + customerId + " was not found.");
        }
        if (items == null || items.isEmpty()) {
            throw new BusinessException("An invoice needs at least one line item.");
        }
        if (!InputValidator.isValidDate(invoiceDate) || !InputValidator.isValidDate(dueDate)) {
            throw new BusinessException("Enter a valid invoice date and due date (yyyy-MM-dd).");
        }
        if (dueDate.compareTo(invoiceDate) < 0) {
            throw new BusinessException("The due date cannot be before the invoice date.");
        }

        BigDecimal subtotal = BigDecimal.ZERO;
        for (InvoiceItem item : items) {
            if (!InputValidator.isValidString(item.getItemName())) {
                throw new BusinessException("Every line item needs a description.");
            }
            if (!InputValidator.isValidQuantity(item.getQuantity())) {
                throw new BusinessException("Quantity must be at least 1.");
            }
            if (!InputValidator.isValidAmount(item.getUnitPrice())) {
                throw new BusinessException("Unit price must be greater than zero.");
            }
            item.calculateSubtotal();
            subtotal = subtotal.add(item.getSubtotal());
        }

        BigDecimal safeDiscount = discount == null ? BigDecimal.ZERO : discount;
        if (safeDiscount.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("Discount cannot be negative.");
        }
        if (safeDiscount.compareTo(subtotal) >= 0) {
            throw new BusinessException("Discount must be less than the subtotal.");
        }

        BigDecimal safePercent = gstPercent == null ? BigDecimal.ZERO : gstPercent;
        if (safePercent.compareTo(BigDecimal.ZERO) < 0 || safePercent.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new BusinessException("GST percentage must be between 0 and 100.");
        }
        BigDecimal taxable = subtotal.subtract(safeDiscount);
        BigDecimal tax = gstPercent == null || safePercent.compareTo(BigDecimal.ZERO) == 0
                ? (gstAmount == null ? BigDecimal.ZERO : gstAmount)
                : taxable.multiply(safePercent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        if (tax.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("GST amount cannot be negative.");
        }

        BigDecimal total = subtotal.subtract(safeDiscount).add(tax).setScale(2, RoundingMode.HALF_UP);
        if (total.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("The invoice total must be greater than zero.");
        }

        String invoiceNumber = invoiceDAO.generateInvoiceNumber(prefix);
        Invoice invoice = new Invoice(invoiceNumber, customerId, safeDiscount, tax, invoiceDate, dueDate);
        invoice.setSubtotal(subtotal.setScale(2, RoundingMode.HALF_UP));
        invoice.setGstPercent(safePercent);
        invoice.setTotalAmount(total);
        invoice.setAmountPaid(BigDecimal.ZERO);
        invoice.setItems(items);
        invoice.setNotes(notes);
        invoice.setStatus("DRAFT".equalsIgnoreCase(status) ? "DRAFT" : "UNPAID");
        return invoiceDAO.addInvoice(invoice);
    }

    // ------------------------------------------------------------------
    // Update
    // ------------------------------------------------------------------

    public boolean updateInvoice(int invoiceId, int customerId, List<InvoiceItem> items, BigDecimal discount,
                                 BigDecimal gstPercent, String invoiceDate, String dueDate, String notes)
            throws SQLException {
        Invoice existing = requireInvoice(invoiceId);
        if (existing.isPaid() || existing.isCancelled()) {
            throw new BusinessException("Paid or cancelled invoices cannot be edited.");
        }
        if (existing.getAmountPaid().compareTo(BigDecimal.ZERO) > 0) {
            throw new BusinessException("This invoice already has payments recorded. Create a new invoice instead.");
        }
        if (items == null || items.isEmpty()) {
            throw new BusinessException("An invoice needs at least one line item.");
        }
        if (!InputValidator.isValidDate(invoiceDate) || !InputValidator.isValidDate(dueDate)) {
            throw new BusinessException("Enter a valid invoice date and due date.");
        }
        if (dueDate.compareTo(invoiceDate) < 0) {
            throw new BusinessException("The due date cannot be before the invoice date.");
        }

        BigDecimal subtotal = BigDecimal.ZERO;
        for (InvoiceItem item : items) {
            if (!InputValidator.isValidString(item.getItemName())) {
                throw new BusinessException("Every line item needs a description.");
            }
            if (!InputValidator.isValidQuantity(item.getQuantity())) {
                throw new BusinessException("Quantity must be at least 1.");
            }
            if (!InputValidator.isValidAmount(item.getUnitPrice())) {
                throw new BusinessException("Unit price must be greater than zero.");
            }
            item.calculateSubtotal();
            subtotal = subtotal.add(item.getSubtotal());
        }
        BigDecimal safeDiscount = discount == null ? BigDecimal.ZERO : discount;
        if (safeDiscount.compareTo(BigDecimal.ZERO) < 0 || safeDiscount.compareTo(subtotal) >= 0) {
            throw new BusinessException("Discount must be between zero and the subtotal.");
        }
        BigDecimal safePercent = gstPercent == null ? BigDecimal.ZERO : gstPercent;
        if (safePercent.compareTo(BigDecimal.ZERO) < 0 || safePercent.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new BusinessException("GST percentage must be between 0 and 100.");
        }
        BigDecimal taxable = subtotal.subtract(safeDiscount);
        BigDecimal tax = taxable.multiply(safePercent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal total = subtotal.subtract(safeDiscount).add(tax).setScale(2, RoundingMode.HALF_UP);

        existing.setCustomerId(customerId);
        existing.setSubtotal(subtotal.setScale(2, RoundingMode.HALF_UP));
        existing.setDiscount(safeDiscount);
        existing.setGstPercent(safePercent);
        existing.setGstAmount(tax);
        existing.setTotalAmount(total);
        existing.setInvoiceDate(invoiceDate);
        existing.setDueDate(dueDate);
        existing.setNotes(notes);
        existing.setItems(items);
        return invoiceDAO.updateInvoice(existing);
    }

    // ------------------------------------------------------------------
    // Reads
    // ------------------------------------------------------------------

    public List<Invoice> getAllInvoices() throws SQLException {
        return invoiceDAO.getAllInvoices();
    }

    public Invoice getInvoiceById(int invoiceId) throws SQLException {
        return invoiceDAO.getInvoiceById(invoiceId);
    }

    public Invoice requireInvoice(int invoiceId) throws SQLException {
        Invoice invoice = invoiceDAO.getInvoiceById(invoiceId);
        if (invoice == null) {
            throw new NotFoundException("Invoice " + invoiceId + " was not found.");
        }
        return invoice;
    }

    public Invoice getInvoiceByNumber(String number) throws SQLException {
        return invoiceDAO.getInvoiceByNumber(number);
    }

    public List<Invoice> getInvoicesByCustomer(int customerId) throws SQLException {
        return invoiceDAO.getInvoicesByCustomer(customerId);
    }

    public List<Invoice> search(String status, Integer customerId, String search, String from, String to)
            throws SQLException {
        return invoiceDAO.search(status, customerId, search, from, to);
    }

    public List<Invoice> getOverdueInvoices(int limit) throws SQLException {
        return invoiceDAO.getOverdueInvoices(limit);
    }

    /** Peek at the next invoice number without reserving it (create form). */
    public String nextInvoiceNumber(String prefix) throws SQLException {
        return invoiceDAO.generateInvoiceNumber(prefix == null || prefix.isBlank() ? "INV" : prefix.trim());
    }

    /** Promotes a DRAFT invoice to UNPAID so payments can be recorded against it. */
    public boolean finalise(int invoiceId) throws SQLException {
        Invoice invoice = requireInvoice(invoiceId);
        if (!"DRAFT".equalsIgnoreCase(invoice.getStatus())) {
            throw new BusinessException("Only draft invoices need to be finalised.");
        }
        if (invoice.getItems().isEmpty() && invoiceDAO.getItemsByInvoiceId(invoiceId).isEmpty()) {
            throw new BusinessException("Add at least one line item before finalising this invoice.");
        }
        return invoiceDAO.updateInvoicePaymentStatus(invoiceId, invoice.getAmountPaid(), Invoice.STATUS_UNPAID);
    }

    public List<Invoice> getUpcomingInvoices(int days, int limit) throws SQLException {
        return invoiceDAO.getUpcomingInvoices(days, limit);
    }

    public List<Invoice> getRecentInvoices(int limit) throws SQLException {
        return invoiceDAO.getRecentInvoices(limit);
    }

    public List<InvoiceItem> getItems(int invoiceId) throws SQLException {
        return invoiceDAO.getItemsByInvoiceId(invoiceId);
    }

    /** Items joined into a single readable line for CSV/PDF exports (Stream API). */
    public String describeItems(int invoiceId) throws SQLException {
        return invoiceDAO.getItemsByInvoiceId(invoiceId).stream()
                .map(i -> i.getQuantity() + " x " + i.getItemName())
                .collect(Collectors.joining("; "));
    }

    // ------------------------------------------------------------------
    // Status changes
    // ------------------------------------------------------------------

    public boolean cancelInvoice(int invoiceId) throws SQLException {
        Invoice invoice = requireInvoice(invoiceId);
        if (invoice.isCancelled()) {
            throw new BusinessException("This invoice is already cancelled.");
        }
        if (invoice.isPaid()) {
            throw new BusinessException("A paid invoice cannot be cancelled.");
        }
        if (invoice.getAmountPaid().compareTo(BigDecimal.ZERO) > 0) {
            throw new BusinessException(
                    "This invoice has received " + invoice.getAmountPaid()
                            + " in payments. Refund or adjust the payments before cancelling.");
        }
        return invoiceDAO.cancelInvoice(invoiceId);
    }

    public boolean deleteInvoice(int invoiceId) throws SQLException {
        Invoice invoice = requireInvoice(invoiceId);
        if (invoice.getAmountPaid().compareTo(BigDecimal.ZERO) > 0) {
            throw new BusinessException("Invoices with recorded payments cannot be deleted.");
        }
        if (!"DRAFT".equals(invoice.getStatus()) && !"CANCELLED".equals(invoice.getStatus())) {
            throw new BusinessException("Only draft or cancelled invoices can be deleted. Cancel the invoice first.");
        }
        boolean deleted = invoiceDAO.deleteInvoice(invoiceId);
        if (!deleted) {
            throw new BusinessException("The invoice could not be deleted.");
        }
        return true;
    }

    // ------------------------------------------------------------------
    // Aggregates
    // ------------------------------------------------------------------

    public BigDecimal getTotalInvoiceValue() throws SQLException {
        return invoiceDAO.getTotalInvoiceValue();
    }

    public BigDecimal getTotalPaymentsReceived() throws SQLException {
        return invoiceDAO.getTotalPaymentsReceived();
    }

    public BigDecimal getTotalOutstanding() throws SQLException {
        return invoiceDAO.getTotalOutstanding();
    }

    public java.util.Map<String, Integer> getStatusCounts() throws SQLException {
        return invoiceDAO.countByStatus();
    }

    /**
     * Recomputes {@code amount_paid} from the payments table (data-integrity
     * repair). Used by an admin-style maintenance endpoint and by tests.
     */
    public BigDecimal recalculatePaid(int invoiceId) throws SQLException {
        Invoice invoice = requireInvoice(invoiceId);
        BigDecimal paid = paymentDAO.getTotalPaidForInvoice(invoiceId);
        String status;
        if (invoice.isCancelled()) {
            status = Invoice.STATUS_CANCELLED;
        } else if (paid.compareTo(BigDecimal.ZERO) == 0) {
            status = Invoice.STATUS_UNPAID;
        } else if (paid.compareTo(invoice.getTotalAmount()) >= 0) {
            status = Invoice.STATUS_PAID;
        } else {
            status = Invoice.STATUS_PARTIALLY_PAID;
        }
        invoiceDAO.updateInvoicePaymentStatus(invoiceId, paid, status);
        return paid;
    }

    /** Exposes the shared pool for the scheduler's health check. */
    public boolean databaseHealthy() {
        return DBConnection.testConnection();
    }
}
