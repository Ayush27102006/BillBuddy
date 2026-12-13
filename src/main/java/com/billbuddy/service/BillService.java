package com.billbuddy.service;

import com.billbuddy.dao.BillDAO;
import com.billbuddy.dao.CategoryDAO;
import com.billbuddy.exception.BusinessException;
import com.billbuddy.exception.NotFoundException;
import com.billbuddy.model.Bill;
import com.billbuddy.util.InputValidator;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/**
 * Business rules for recurring bills.
 *
 * <p>The interesting logic is date arithmetic: advancing a weekly, monthly or
 * yearly due date correctly (including month-end clamping such as 31 Jan → 28
 * Feb) and keeping the schedule consistent when a bill is marked as paid.</p>
 */
public class BillService {

    private final BillDAO billDAO = new BillDAO();
    private final CategoryDAO categoryDAO = new CategoryDAO();

    public int addBill(String billName, String category, BigDecimal amount, String frequency,
                       String dueDate, String paymentMethod, boolean autoGenerate, String notes)
            throws SQLException {
        if (!InputValidator.isValidString(billName)) {
            throw new BusinessException("Bill name is required.");
        }
        if (!InputValidator.isValidAmount(amount)) {
            throw new BusinessException("Bill amount must be greater than zero.");
        }
        if (!InputValidator.isValidFrequency(frequency)) {
            throw new BusinessException("Frequency must be WEEKLY, MONTHLY or YEARLY.");
        }
        if (!InputValidator.isValidDate(dueDate)) {
            throw new BusinessException("Enter a valid next due date (yyyy-MM-dd).");
        }
        String method = paymentMethod == null || paymentMethod.isBlank()
                ? null : InputValidator.normaliseMethod(paymentMethod);
        if (method != null && !InputValidator.isValidPaymentMethod(method)) {
            throw new BusinessException("Choose a valid payment method.");
        }

        Bill bill = new Bill(billName.trim(), blankToNull(category), amount,
                frequency.trim().toUpperCase(), dueDate.trim());
        bill.setPaymentMethod(method);
        bill.setAutoGenerate(autoGenerate);
        bill.setNotes(blankToNull(notes));
        return billDAO.addBill(bill);
    }

    public List<Bill> getAllBills() throws SQLException {
        return billDAO.getAllBills();
    }

    public Bill requireBill(int billId) throws SQLException {
        Bill bill = billDAO.getBillById(billId);
        if (bill == null) {
            throw new NotFoundException("Bill " + billId + " was not found.");
        }
        return bill;
    }

    public boolean updateBill(int billId, String billName, String category, BigDecimal amount,
                              String frequency, String nextDueDate, String paymentMethod,
                              boolean autoGenerate, String notes, String status) throws SQLException {
        Bill bill = requireBill(billId);
        if (!InputValidator.isValidString(billName)) {
            throw new BusinessException("Bill name is required.");
        }
        if (!InputValidator.isValidAmount(amount)) {
            throw new BusinessException("Bill amount must be greater than zero.");
        }
        if (!InputValidator.isValidFrequency(frequency)) {
            throw new BusinessException("Frequency must be WEEKLY, MONTHLY or YEARLY.");
        }
        if (!InputValidator.isValidDate(nextDueDate)) {
            throw new BusinessException("Enter a valid next due date (yyyy-MM-dd).");
        }
        String cleanStatus = status == null ? bill.getStatus() : status.trim().toUpperCase();
        if (!cleanStatus.equals("ACTIVE") && !cleanStatus.equals("PAUSED")
                && !cleanStatus.equals("CANCELLED")) {
            throw new BusinessException("Bill status must be ACTIVE, PAUSED or CANCELLED.");
        }
        String method = paymentMethod == null || paymentMethod.isBlank()
                ? null : InputValidator.normaliseMethod(paymentMethod);
        if (method != null && !InputValidator.isValidPaymentMethod(method)) {
            throw new BusinessException("Choose a valid payment method.");
        }

        bill.setBillName(billName.trim());
        bill.setCategory(blankToNull(category));
        bill.setAmount(amount);
        bill.setFrequency(frequency.trim().toUpperCase());
        bill.setNextDueDate(nextDueDate.trim());
        bill.setPaymentMethod(method);
        bill.setAutoGenerate(autoGenerate);
        bill.setNotes(blankToNull(notes));
        bill.setStatus(cleanStatus);
        return billDAO.updateBill(bill);
    }

    /**
     * Marks a bill as paid: records today as the last paid date and moves the
     * next due date forward by exactly one period.
     */
    public Bill markPaid(int billId, String paidDate) throws SQLException {
        Bill bill = requireBill(billId);
        if ("CANCELLED".equalsIgnoreCase(bill.getStatus())) {
            throw new BusinessException("A cancelled bill cannot be marked as paid.");
        }
        String date = paidDate == null || paidDate.isBlank() ? LocalDate.now().toString() : paidDate.trim();
        if (!InputValidator.isValidDate(date)) {
            throw new BusinessException("Enter a valid paid date (yyyy-MM-dd).");
        }
        if (LocalDate.parse(date).isAfter(LocalDate.now())) {
            throw new BusinessException("The paid date cannot be in the future.");
        }
        String currentDue = bill.getNextDueDate() != null ? bill.getNextDueDate() : bill.getDueDate();
        String nextDue = advance(currentDue, bill.getFrequency());
        billDAO.updateBillSchedule(billId, nextDue, date, bill.getStatus());
        bill.setNextDueDate(nextDue);
        bill.setLastPaidDate(date);
        return bill;
    }

    /** Pause or resume the automatic reminder for a bill. */
    public Bill setStatus(int billId, String status) throws SQLException {
        Bill bill = requireBill(billId);
        String clean = status == null ? "" : status.trim().toUpperCase();
        if (!clean.equals("ACTIVE") && !clean.equals("PAUSED") && !clean.equals("CANCELLED")) {
            throw new BusinessException("Status must be ACTIVE, PAUSED or CANCELLED.");
        }
        if ("CANCELLED".equals(clean)) {
            throw new BusinessException("Use the delete action to remove a bill permanently.");
        }
        billDAO.setBillStatus(billId, clean);
        bill.setStatus(clean);
        return bill;
    }

    public boolean deleteBill(int billId) throws SQLException {
        requireBill(billId);
        return billDAO.deleteBill(billId);
    }

    public List<Bill> getUpcomingBills(int limit) throws SQLException {
        return billDAO.getUpcomingBills(Math.max(1, Math.min(limit, 50)));
    }

    public List<Bill> getBillsDueWithin(int days) throws SQLException {
        return billDAO.getBillsDueWithin(Math.max(0, days));
    }

    public BigDecimal getMonthlyRecurringTotal() throws SQLException {
        return billDAO.getMonthlyRecurringTotal();
    }

    /** Creates a bill from a category name so the UI can suggest categories. */
    public List<String> suggestExpenseCategories() throws SQLException {
        return categoryDAO.getCategoriesByType("EXPENSE").stream()
                .map(c -> c.getCategoryName())
                .toList();
    }

    /**
     * Advances an ISO date by one billing period.
     *
     * <p>Month arithmetic clamps to the last valid day: 31 Jan + 1 month is
     * 28 Feb (or 29 Feb in a leap year), never 3 March. This is exactly what
     * {@link YearMonth#plusMonths} does for us.</p>
     */
    public static String advance(String isoDate, String frequency) {
        LocalDate date = LocalDate.parse(isoDate);
        String freq = frequency == null ? "MONTHLY" : frequency.trim().toUpperCase();
        LocalDate next = switch (freq) {
            case "WEEKLY" -> date.plusWeeks(1);
            case "YEARLY" -> date.plusYears(1);
            default -> {
                YearMonth month = YearMonth.from(date).plusMonths(1);
                int day = Math.min(date.getDayOfMonth(), month.lengthOfMonth());
                yield month.atDay(day);
            }
        };
        return next.toString();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
