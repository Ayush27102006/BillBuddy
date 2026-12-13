package com.billbuddy.service;

import com.billbuddy.dao.BillDAO;
import com.billbuddy.dao.InvoiceDAO;
import com.billbuddy.exception.NotFoundException;
import com.billbuddy.model.Bill;
import com.billbuddy.model.Invoice;
import com.billbuddy.model.Reminder;
import com.billbuddy.util.AppContext;
import com.billbuddy.util.FormatUtils;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

/**
 * The in-app notification centre.
 *
 * <p>{@link #scan()} walks the user's unpaid invoices and active bills and
 * materialises reminders. Insertion uses {@code INSERT IGNORE} against a unique
 * key, so running the scan on every application start (or every hour) never
 * produces duplicates — the operation is idempotent.</p>
 */
public class ReminderService {

    private final BillDAO billDAO = new BillDAO();
    private final InvoiceDAO invoiceDAO = new InvoiceDAO();

    /** Generates every reminder that should exist right now for the current user. */
    public int scan() throws SQLException {
        return scan(AppContext.getUserId(), 7);
    }

    /**
     * @param userId   account to scan
     * @param dueDays  how many days ahead counts as "due soon"
     * @return number of new reminders created
     */
    public int scan(int userId, int dueDays) throws SQLException {
        int previous = AppContext.getUserId();
        AppContext.setUserId(userId);
        try {
            int created = 0;
            LocalDate today = LocalDate.now();

            // ---- Unpaid invoices: due soon and overdue -------------------
            for (Invoice invoice : invoiceDAO.getAllInvoices()) {
                if (invoice.isCancelled() || invoice.isDraft() || invoice.isPaid()) {
                    continue;
                }
                BigDecimal outstanding = invoice.getOutstandingBalance();
                if (outstanding.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                LocalDate due = LocalDate.parse(invoice.getDueDate());
                if (due.isBefore(today)) {
                    created += add(new Reminder(
                            Reminder.TYPE_INVOICE_OVERDUE,
                            today.toString(),
                            "Invoice " + invoice.getInvoiceNumber() + " is overdue",
                            FormatUtils.currency(outstanding) + " is still outstanding"
                                    + (invoice.getCustomerName() == null ? "" : " from " + invoice.getCustomerName())
                                    + ". Due " + FormatUtils.prettyDate(invoice.getDueDate()) + "."),
                            invoice.getInvoiceId(), null, outstanding, "invoices.html?invoice=" + invoice.getInvoiceId());
                } else if (!due.isAfter(today.plusDays(dueDays))) {
                    created += add(new Reminder(
                            Reminder.TYPE_INVOICE_DUE,
                            today.toString(),
                            "Invoice " + invoice.getInvoiceNumber() + " is due soon",
                            FormatUtils.currency(outstanding) + " is due on "
                                    + FormatUtils.prettyDate(invoice.getDueDate()) + "."),
                            invoice.getInvoiceId(), null, outstanding,
                            "invoices.html?invoice=" + invoice.getInvoiceId());
                }
            }

            // ---- Recurring bills -----------------------------------------
            for (Bill bill : billDAO.getAllBills()) {
                if (!bill.isActive() || bill.getNextDueDate() == null) {
                    continue;
                }
                LocalDate due = LocalDate.parse(bill.getNextDueDate());
                if (!due.isAfter(today.plusDays(dueDays))) {
                    String when = due.isBefore(today) ? "was due " + FormatUtils.prettyDate(bill.getNextDueDate())
                            : "is due " + FormatUtils.prettyDate(bill.getNextDueDate());
                    created += add(new Reminder(
                            Reminder.TYPE_BILL_DUE,
                            today.toString(),
                            bill.getBillName() + " " + (due.isBefore(today) ? "is overdue" : "is due soon"),
                            FormatUtils.currency(bill.getAmount()) + " " + when + "."),
                            null, bill.getBillId(), bill.getAmount(),
                            "recurring-bills.html?bill=" + bill.getBillId());
                }
            }
            return created;
        } finally {
            AppContext.setUserId(previous);
        }
    }

    private int add(Reminder reminder, Integer invoiceId, Integer billId, BigDecimal amount, String link)
            throws SQLException {
        reminder.setInvoiceId(invoiceId);
        reminder.setBillId(billId);
        reminder.setAmount(amount);
        reminder.setLink(link);
        reminder.setReminderStatus("PENDING");
        return billDAO.createReminderIfAbsent(reminder) ? 1 : 0;
    }

    public List<Reminder> getReminders(int limit) throws SQLException {
        return billDAO.getReminders(Math.max(1, Math.min(limit, 200)));
    }

    public int countUnread() throws SQLException {
        return billDAO.countUnread();
    }

    public boolean markRead(int reminderId) throws SQLException {
        if (reminderId <= 0) {
            throw new NotFoundException("That reminder was not found.");
        }
        return billDAO.markRead(reminderId);
    }

    public int markAllRead() throws SQLException {
        return billDAO.markAllRead();
    }

    public boolean delete(int reminderId) throws SQLException {
        if (reminderId <= 0) {
            throw new NotFoundException("That reminder was not found.");
        }
        return billDAO.deleteReminder(reminderId);
    }

    /** Adds a manual reminder so the notification centre is not read-only. */
    public int createManual(String title, String message, String date, String link) throws SQLException {
        if (title == null || title.isBlank()) {
            throw new com.billbuddy.exception.BusinessException("A reminder needs a title.");
        }
        String reminderDate = date == null || date.isBlank() ? LocalDate.now().toString() : date.trim();
        if (!com.billbuddy.util.InputValidator.isValidDate(reminderDate)) {
            throw new com.billbuddy.exception.BusinessException("Enter a valid reminder date (yyyy-MM-dd).");
        }
        Reminder reminder = new Reminder(Reminder.TYPE_BILL_DUE, reminderDate,
                title.trim(), message == null ? null : message.trim());
        reminder.setLink(link);
        reminder.setReminderStatus("PENDING");
        return billDAO.createReminderIfAbsent(reminder) ? 1 : 0;
    }
}
