package com.billbuddy.web;

import com.billbuddy.dao.TransactionDAO;
import com.billbuddy.model.Transaction;
import com.billbuddy.service.TransactionService;
import com.billbuddy.util.FormatUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Income and expense records.
 *
 * <p>One controller serves both {@code /api/income} and {@code /api/expenses}
 * because the two are the same entity viewed through a type filter. That is a
 * deliberate choice: it keeps validation, CSV export and pagination behaviour
 * identical for both pages.</p>
 */
@RestController
public class TransactionController {

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    public record TransactionRequest(
            @NotNull(message = "Choose a category.") Integer categoryId,
            @NotNull(message = "Amount is required.")
            @DecimalMin(value = "0.01", message = "Amount must be greater than zero.") BigDecimal amount,
            @Size(max = 255, message = "Description cannot be longer than 255 characters.") String description,
            @Pattern(regexp = "^\\d{4}-\\d{2}-\\d{2}$", message = "Use the date format yyyy-MM-dd.") String date,
            String paymentMethod,
            String notes
    ) {
    }

    // ------------------------------------------------------------------
    // Income / Expense collections
    // ------------------------------------------------------------------

    @GetMapping("/api/income")
    public ResponseEntity<Map<String, Object>> income(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(defaultValue = "date") String sort,
            @RequestParam(defaultValue = "desc") String dir,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "25") int size) throws SQLException {
        return list("INCOME", from, to, categoryId, search, minAmount, maxAmount, sort, dir, page, size);
    }

    @GetMapping("/api/expenses")
    public ResponseEntity<Map<String, Object>> expenses(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(defaultValue = "date") String sort,
            @RequestParam(defaultValue = "desc") String dir,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "25") int size) throws SQLException {
        return list("EXPENSE", from, to, categoryId, search, minAmount, maxAmount, sort, dir, page, size);
    }

    @PostMapping("/api/income")
    public ResponseEntity<Map<String, Object>> addIncome(@Valid @RequestBody TransactionRequest request)
            throws SQLException {
        return add("INCOME", request);
    }

    @PostMapping("/api/expenses")
    public ResponseEntity<Map<String, Object>> addExpense(@Valid @RequestBody TransactionRequest request)
            throws SQLException {
        return add("EXPENSE", request);
    }

    // ------------------------------------------------------------------
    // Single record
    // ------------------------------------------------------------------

    @GetMapping("/api/transactions/{id}")
    public ResponseEntity<Map<String, Object>> get(@PathVariable int id) throws SQLException {
        Transaction transaction = transactionService.getTransactionById(id);
        if (transaction == null) {
            throw new com.billbuddy.exception.NotFoundException("Transaction " + id + " was not found.");
        }
        return ApiResponse.ok(toRow(transaction));
    }

    @PutMapping("/api/transactions/{id}")
    public ResponseEntity<Map<String, Object>> update(@PathVariable int id,
                                                      @Valid @RequestBody TransactionRequest request)
            throws SQLException {
        Transaction existing = transactionService.getTransactionById(id);
        if (existing == null) {
            throw new com.billbuddy.exception.NotFoundException("Transaction " + id + " was not found.");
        }
        transactionService.updateTransaction(id, request.categoryId(), request.amount(),
                request.description(), request.date(), request.paymentMethod(), request.notes());
        return ApiResponse.ok(toRow(transactionService.getTransactionById(id)));
    }

    @DeleteMapping("/api/transactions/{id}")
    public ResponseEntity<Map<String, Object>> delete(@PathVariable int id) throws SQLException {
        transactionService.deleteTransaction(id);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("deleted", id);
        return ApiResponse.ok(data);
    }

    // ------------------------------------------------------------------
    // History / export
    // ------------------------------------------------------------------

    /** The paginated transaction history with every filter and sort option. */
    @GetMapping("/api/transactions")
    public ResponseEntity<Map<String, Object>> history(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(defaultValue = "date") String sort,
            @RequestParam(defaultValue = "desc") String dir,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "25") int size) throws SQLException {
        return list(type, from, to, categoryId, search, minAmount, maxAmount, sort, dir, page, size);
    }

    @GetMapping("/api/transactions/export")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount) throws SQLException {
        TransactionDAO.TransactionFilter filter = new TransactionDAO.TransactionFilter(
                normaliseType(type), categoryId, blankToNull(from), blankToNull(to),
                minAmount, maxAmount, blankToNull(search), "date", "desc", 5000, 0);
        List<Transaction> rows = transactionService.search(filter);

        StringBuilder csv = new StringBuilder();
        csv.append("Transaction ID,Date,Type,Category,Description,Amount,Payment Method,Notes\n");
        for (Transaction t : rows) {
            csv.append(t.getTransactionId()).append(',')
               .append(FormatUtils.csv(t.getTransactionDate())).append(',')
               .append(t.getTransactionType()).append(',')
               .append(FormatUtils.csv(t.getCategoryName())).append(',')
               .append(FormatUtils.csv(t.getDescription())).append(',')
               .append(t.getAmount()).append(',')
               .append(FormatUtils.csv(t.getPaymentMethod())).append(',')
               .append(FormatUtils.csv(t.getNotes())).append('\n');
        }
        String filename = (type == null ? "transactions" : type.toLowerCase() + "s") + "-billbuddy.csv";
        return CustomerController.csvResponse(csv.toString(), filename);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private ResponseEntity<Map<String, Object>> list(String type, String from, String to, Integer categoryId,
                                                     String search, BigDecimal minAmount, BigDecimal maxAmount,
                                                     String sort, String dir, int page, int size)
            throws SQLException {
        int safeSize = Math.min(Math.max(size, 1), 200);
        int safePage = Math.max(page, 1);
        TransactionDAO.TransactionFilter filter = new TransactionDAO.TransactionFilter(
                normaliseType(type), categoryId, blankToNull(from), blankToNull(to),
                minAmount, maxAmount, blankToNull(search), sort, dir,
                safeSize, (safePage - 1) * safeSize);

        List<Transaction> transactions = transactionService.search(filter);
        int total = transactionService.count(filter);

        BigDecimal sum = BigDecimal.ZERO;
        BigDecimal incomeSum = BigDecimal.ZERO;
        BigDecimal expenseSum = BigDecimal.ZERO;
        for (Transaction t : transactions) {
            sum = sum.add(t.getAmount());
            if (t.isIncome()) {
                incomeSum = incomeSum.add(t.getAmount());
            } else {
                expenseSum = expenseSum.add(t.getAmount());
            }
        }
        java.util.Map<String, Object> totals = transactionService.totals(filter);

        List<Map<String, Object>> rows = new ArrayList<>();
        for (Transaction t : transactions) {
            rows.add(toRow(t));
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("transactions", rows);
        data.put("page", safePage);
        data.put("size", safeSize);
        data.put("total", total);
        data.put("totalPages", total == 0 ? 1 : (int) Math.ceil(total / (double) safeSize));
        data.put("sum", sum);
        data.put("incomeSum", incomeSum);
        data.put("expenseSum", expenseSum);
        data.put("totals", totals);
        data.put("hasMore", safePage * safeSize < total);
        data.put("paymentMethods", transactionService.getPaymentMethods());
        return ApiResponse.ok(data);
    }

    private ResponseEntity<Map<String, Object>> add(String type, TransactionRequest request) throws SQLException {
        String date = request.date() == null || request.date().isBlank()
                ? java.time.LocalDate.now().toString() : request.date();
        int id = transactionService.addTransaction(request.categoryId(), type, request.amount(),
                request.description(), date, request.paymentMethod(), request.notes());
        String label = "INCOME".equals(type) ? "Income" : "Expense";
        return ApiResponse.created(toRow(transactionService.getTransactionById(id)), label + " recorded.");
    }

    private String normaliseType(String type) {
        if (type == null || type.isBlank() || "ALL".equalsIgnoreCase(type)) {
            return null;
        }
        String value = type.trim().toUpperCase();
        return "INCOME".equals(value) || "EXPENSE".equals(value) ? value : null;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private Map<String, Object> toRow(Transaction t) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("transactionId", t.getTransactionId());
        row.put("type", t.getTransactionType());
        row.put("categoryId", t.getCategoryId());
        row.put("category", t.getCategoryName());
        row.put("color", t.getCategoryColor());
        row.put("amount", t.getAmount());
        row.put("formatted", FormatUtils.currency(t.getAmount()));
        row.put("signed", t.getSignedAmount());
        row.put("description", t.getDescription());
        row.put("date", t.getTransactionDate());
        row.put("prettyDate", FormatUtils.prettyDate(t.getTransactionDate()));
        row.put("paymentMethod", t.getPaymentMethod());
        row.put("notes", t.getNotes());
        return row;
    }
}
