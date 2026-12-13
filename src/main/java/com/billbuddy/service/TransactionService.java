package com.billbuddy.service;

import com.billbuddy.dao.CategoryDAO;
import com.billbuddy.dao.TransactionDAO;
import com.billbuddy.exception.BusinessException;
import com.billbuddy.exception.NotFoundException;
import com.billbuddy.model.Category;
import com.billbuddy.model.Transaction;
import com.billbuddy.util.InputValidator;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Business rules for personal income and expenses.
 *
 * <p>Kept the original method signatures so the console application compiles
 * unchanged; the extra overloads add payment method / notes for the website.</p>
 */
public class TransactionService {

    private final TransactionDAO transactionDAO = new TransactionDAO();
    private final CategoryDAO categoryDAO = new CategoryDAO();

    // ---------------------------------------------------------------
    // Original console API (unchanged signatures)
    // ---------------------------------------------------------------

    public int addTransaction(int categoryId, String transactionType, BigDecimal amount,
                              String description, String date) throws SQLException {
        return addTransaction(categoryId, transactionType, amount, description, date, null, null);
    }

    public boolean updateTransaction(int transactionId, int categoryId, BigDecimal amount,
                                     String description, String date) throws SQLException {
        return updateTransaction(transactionId, categoryId, amount, description, date, null, null);
    }

    // ---------------------------------------------------------------
    // Extended API used by the web layer
    // ---------------------------------------------------------------

    public int addTransaction(int categoryId, String transactionType, BigDecimal amount, String description,
                              String date, String paymentMethod, String notes) throws SQLException {
        if (!InputValidator.isValidAmount(amount)) {
            throw new BusinessException("Amount must be greater than zero.");
        }
        if (!InputValidator.isValidTransactionType(transactionType)) {
            throw new BusinessException("Transaction type must be INCOME or EXPENSE.");
        }
        if (!InputValidator.isValidDate(date)) {
            throw new BusinessException("Enter a valid date in yyyy-MM-dd format.");
        }
        Category category = requireMatchingCategory(categoryId, transactionType);
        if (description != null && description.length() > 255) {
            throw new BusinessException("Description cannot be longer than 255 characters.");
        }
        String method = paymentMethod == null || paymentMethod.isBlank()
                ? null : InputValidator.normaliseMethod(paymentMethod);
        if (method != null && !InputValidator.isValidPaymentMethod(method)) {
            throw new BusinessException("Choose a valid payment method.");
        }
        Transaction transaction = new Transaction(category.getCategoryId(), transactionType.toUpperCase(),
                amount, description, date);
        transaction.setPaymentMethod(method);
        transaction.setNotes(notes);
        return transactionDAO.addTransaction(transaction);
    }

    public boolean updateTransaction(int transactionId, int categoryId, BigDecimal amount, String description,
                                     String date, String paymentMethod, String notes) throws SQLException {
        if (!InputValidator.isValidAmount(amount)) {
            throw new BusinessException("Amount must be greater than zero.");
        }
        if (date == null || date.isBlank()) {
            throw new BusinessException("Enter a valid date in yyyy-MM-dd format.");
        }
        if (!InputValidator.isValidDate(date)) {
            throw new BusinessException("Enter a valid date in yyyy-MM-dd format.");
        }
        Transaction existing = transactionDAO.getTransactionById(transactionId);
        if (existing == null) {
            throw new NotFoundException("Transaction " + transactionId + " was not found.");
        }
        Category category = categoryDAO.getCategoryById(categoryId);
        if (category == null) {
            throw new NotFoundException("Category " + categoryId + " was not found.");
        }
        if (!category.getCategoryType().equalsIgnoreCase(existing.getTransactionType())) {
            throw new BusinessException("Category type does not match this transaction type.");
        }
        existing.setCategoryId(categoryId);
        existing.setAmount(amount);
        existing.setDescription(description);
        existing.setTransactionDate(date);
        if (paymentMethod != null) {
            existing.setPaymentMethod(paymentMethod.isBlank() ? null : InputValidator.normaliseMethod(paymentMethod));
        }
        if (notes != null) {
            existing.setNotes(notes);
        }
        return transactionDAO.updateTransaction(existing);
    }

    public List<Transaction> getAllTransactions() throws SQLException {
        return transactionDAO.getAllTransactions();
    }

    public List<Transaction> getIncomeTransactions() throws SQLException {
        return transactionDAO.getTransactionsByType("INCOME");
    }

    public List<Transaction> getExpenseTransactions() throws SQLException {
        return transactionDAO.getTransactionsByType("EXPENSE");
    }

    public List<Transaction> getTransactionsByCategory(String type, int categoryId) throws SQLException {
        return transactionDAO.getTransactionsByCategory(type, categoryId);
    }

    public List<Transaction> getTransactionsByDateRange(String type, String from, String to) throws SQLException {
        if (!InputValidator.isValidDate(from) || !InputValidator.isValidDate(to)) {
            throw new BusinessException("Enter valid From and To dates (yyyy-MM-dd).");
        }
        if (from.compareTo(to) > 0) {
            throw new BusinessException("The From date cannot be after the To date.");
        }
        return transactionDAO.getTransactionsByDateRange(type, from, to);
    }

    public List<Transaction> getHistory(String from, String to) throws SQLException {
        if (!InputValidator.isValidDate(from) || !InputValidator.isValidDate(to)) {
            throw new BusinessException("Enter valid From and To dates (yyyy-MM-dd).");
        }
        if (from.compareTo(to) > 0) {
            throw new BusinessException("The From date cannot be after the To date.");
        }
        return transactionDAO.getHistory(from, to);
    }

    public List<Transaction> getTransactionsByMonth(String type, int year, int month) throws SQLException {
        if (month < 1 || month > 12) {
            throw new BusinessException("Month must be between 1 and 12.");
        }
        return transactionDAO.getTransactionsByMonth(type, year, month);
    }

    public Transaction getTransactionById(int id) throws SQLException {
        return transactionDAO.getTransactionById(id);
    }

    public BigDecimal getTotalIncome() throws SQLException {
        return transactionDAO.getTotalByType("INCOME");
    }

    public BigDecimal getTotalExpenses() throws SQLException {
        return transactionDAO.getTotalByType("EXPENSE");
    }

    public BigDecimal getNetBalance() throws SQLException {
        return getTotalIncome().subtract(getTotalExpenses());
    }

    public boolean deleteTransaction(int transactionId) throws SQLException {
        if (transactionDAO.getTransactionById(transactionId) == null) {
            throw new NotFoundException("Transaction " + transactionId + " was not found.");
        }
        return transactionDAO.deleteTransaction(transactionId);
    }

    public List<Object[]> getCategoryWiseSummary(String type) throws SQLException {
        return transactionDAO.getCategoryWiseSummary(type);
    }

    public BigDecimal getMonthlyTotal(String type, int year, int month) throws SQLException {
        return transactionDAO.getTotalByTypeAndMonth(type, year, month);
    }

    public List<Transaction> search(TransactionDAO.TransactionFilter filter) throws SQLException {
        return transactionDAO.search(filter);
    }

    public int count(TransactionDAO.TransactionFilter filter) throws SQLException {
        return transactionDAO.count(filter);
    }

    /** Filtered aggregate totals for the ledger KPI strip. */
    public Map<String, Object> totals(TransactionDAO.TransactionFilter filter) throws SQLException {
        return transactionDAO.totals(filter);
    }

    public List<Transaction> getRecentTransactions(int limit) throws SQLException {
        return transactionDAO.getRecentTransactions(limit);
    }

    /** Distinct payment methods actually used, for filter dropdowns. */
    public List<String> getPaymentMethods() throws SQLException {
        return transactionDAO.distinctPaymentMethods();
    }

    /**
     * Month-by-month totals returned as maps for the JSON response.
     * Uses the Stream API to convert the DAO result.
     */
    public Map<String, BigDecimal> monthlyIncomeSeries(int year) throws SQLException {
        return transactionDAO.getMonthlyTotals(year).entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue()[0],
                        (a, b) -> a, java.util.LinkedHashMap::new));
    }

    public Map<String, BigDecimal> monthlyExpenseSeries(int year) throws SQLException {
        return transactionDAO.getMonthlyTotals(year).entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue()[1],
                        (a, b) -> a, java.util.LinkedHashMap::new));
    }

    /** Top N expenses, sorted descending with a Stream (used in reports). */
    public List<Transaction> topExpenses(int year, int limit) throws SQLException {
        return getTransactionsByMonth("EXPENSE", year, 1).stream()
                .sorted((a, b) -> b.getAmount().compareTo(a.getAmount()))
                .limit(limit)
                .collect(Collectors.toList());
    }

    private Category requireMatchingCategory(int categoryId, String transactionType) throws SQLException {
        Category category = categoryDAO.getCategoryById(categoryId);
        if (category == null) {
            throw new NotFoundException("Category " + categoryId + " was not found.");
        }
        if (!category.getCategoryType().equalsIgnoreCase(transactionType)) {
            throw new BusinessException("You selected an " + category.getCategoryType()
                    + " category for an " + transactionType.toUpperCase() + " transaction.");
        }
        return category;
    }

    /** Convenience for date parsing in the API layer. */
    public static LocalDate parseDate(String value) {
        return InputValidator.parseDateOrNull(value);
    }
}
