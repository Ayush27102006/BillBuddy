package com.billbuddy.service;

import com.billbuddy.dao.InvoiceDAO;
import com.billbuddy.dao.PaymentDAO;
import com.billbuddy.exception.BusinessException;
import com.billbuddy.exception.NotFoundException;
import com.billbuddy.model.Invoice;
import com.billbuddy.model.Payment;
import com.billbuddy.util.InputValidator;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Business rules for invoice payments.
 *
 * <p>Guards implemented here (the database alone cannot enforce them):
 * <ul>
 *   <li>No overpayment — the amount can never exceed the outstanding balance.</li>
 *   <li>No payment against a CANCELLED / DRAFT invoice.</li>
 *   <li>No accidental duplicate from a double click.</li>
 *   <li>Payment date cannot be in the future.</li>
 * </ul>
 * The row insert and the invoice status update happen in one JDBC transaction
 * inside {@link PaymentDAO}.</p>
 */
public class PaymentService {

    private final PaymentDAO paymentDAO = new PaymentDAO();
    private final InvoiceDAO invoiceDAO = new InvoiceDAO();

    /** Console-compatible overload (no reference number or notes). */
    public int recordPayment(int invoiceId, BigDecimal amount, String paymentMethod, String paymentDate)
            throws SQLException {
        return recordPayment(invoiceId, amount, paymentMethod, paymentDate, null, null);
    }

    /**
     * Records a payment and atomically settles the invoice.
     *
     * @return the new payment id
     */
    public int recordPayment(int invoiceId, BigDecimal amount, String paymentMethod, String paymentDate,
                             String referenceNumber, String notes) throws SQLException {
        if (!InputValidator.isValidAmount(amount)) {
            throw new BusinessException("Payment amount must be greater than zero.");
        }
        if (!InputValidator.isValidPaymentMethod(paymentMethod)) {
            throw new BusinessException("Choose a valid payment method.");
        }
        if (!InputValidator.isValidDate(paymentDate)) {
            throw new BusinessException("Enter a valid payment date (yyyy-MM-dd).");
        }
        if (LocalDate.parse(paymentDate).isAfter(LocalDate.now())) {
            throw new BusinessException("The payment date cannot be in the future.");
        }

        Invoice invoice = invoiceDAO.getInvoiceById(invoiceId);
        if (invoice == null) {
            throw new NotFoundException("Invoice " + invoiceId + " was not found.");
        }
        if (invoice.isCancelled()) {
            throw new BusinessException("A cancelled invoice cannot receive payments.");
        }
        if ("DRAFT".equalsIgnoreCase(invoice.getStatus())) {
            throw new BusinessException("Finalise the draft invoice before recording a payment.");
        }
        if (invoice.isPaid()) {
            throw new BusinessException("This invoice is already fully paid.");
        }

        BigDecimal outstanding = invoice.getOutstandingBalance();
        if (amount.compareTo(outstanding) > 0) {
            throw new BusinessException("Payment exceeds the outstanding balance of "
                    + com.billbuddy.util.FormatUtils.currency(outstanding) + ".");
        }

        String method = InputValidator.normaliseMethod(paymentMethod);
        if (paymentDAO.existsDuplicate(invoiceId, amount, paymentDate, method)) {
            throw new BusinessException("An identical payment already exists. "
                    + "Change the amount or date if this is a new payment.");
        }

        BigDecimal newAmountPaid = invoice.getAmountPaid().add(amount);
        String newStatus = newAmountPaid.compareTo(invoice.getTotalAmount()) >= 0
                ? Invoice.STATUS_PAID
                : Invoice.STATUS_PARTIALLY_PAID;

        Payment payment = new Payment(invoiceId, amount, method, paymentDate);
        payment.setReferenceNumber(referenceNumber == null || referenceNumber.isBlank() ? null : referenceNumber.trim());
        payment.setNotes(notes == null || notes.isBlank() ? null : notes.trim());
        return paymentDAO.addPayment(payment, newAmountPaid, newStatus);
    }

    public List<Payment> getPaymentsForInvoice(int invoiceId) throws SQLException {
        return paymentDAO.getPaymentsByInvoice(invoiceId);
    }

    public List<Payment> getAllPayments() throws SQLException {
        return paymentDAO.getAllPayments();
    }

    public List<Payment> getRecentPayments(int limit) throws SQLException {
        return paymentDAO.getRecentPayments(Math.max(1, Math.min(limit, 100)));
    }

    public Payment getPaymentById(int paymentId) throws SQLException {
        Payment payment = paymentDAO.getPaymentById(paymentId);
        if (payment == null) {
            throw new NotFoundException("Payment " + paymentId + " was not found.");
        }
        return payment;
    }

    public List<Payment> search(String method, String from, String to, String search) throws SQLException {
        if (from != null && !from.isBlank() && !InputValidator.isValidDate(from)) {
            throw new BusinessException("Enter a valid From date (yyyy-MM-dd).");
        }
        if (to != null && !to.isBlank() && !InputValidator.isValidDate(to)) {
            throw new BusinessException("Enter a valid To date (yyyy-MM-dd).");
        }
        return paymentDAO.search(method, from, to, search);
    }

    public BigDecimal getTotalPaidForInvoice(int invoiceId) throws SQLException {
        return paymentDAO.getTotalPaidForInvoice(invoiceId);
    }

    public BigDecimal getTotalReceived(LocalDate from, LocalDate to) throws SQLException {
        return paymentDAO.getTotalReceived(from, to);
    }

    /** Totals per method, rendered as an ordered map for the reports page. */
    public Map<String, BigDecimal> getTotalsByMethod() throws SQLException {
        Map<String, BigDecimal> totals = new LinkedHashMap<>();
        for (Object[] row : paymentDAO.getTotalsByMethod()) {
            totals.put((String) row[0], (BigDecimal) row[1]);
        }
        return totals;
    }

    /** Payment counts per method, for the little "N payments" labels. */
    public Map<String, Integer> getCountsByMethod() throws SQLException {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Object[] row : paymentDAO.getTotalsByMethod()) {
            counts.put((String) row[0], (Integer) row[2]);
        }
        return counts;
    }

    /** Customer-wise billed / received / outstanding report rows. */
    public List<Map<String, Object>> getCustomerWiseReport() throws SQLException {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object[] row : paymentDAO.getCustomerWiseReport()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("customer", row[0]);
            entry.put("invoiceCount", row[1]);
            entry.put("billed", row[2]);
            entry.put("received", row[3]);
            entry.put("outstanding", row[4]);
            result.add(entry);
        }
        return result;
    }

    /**
     * Rebuilds {@code amount_paid} and the status of an invoice from the payments
     * ledger. Used as a self-repair action and by the integrity tests.
     */
    public BigDecimal reconcileInvoice(int invoiceId) throws SQLException {
        Invoice invoice = invoiceDAO.getInvoiceById(invoiceId);
        if (invoice == null) {
            throw new NotFoundException("Invoice " + invoiceId + " was not found.");
        }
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
}
