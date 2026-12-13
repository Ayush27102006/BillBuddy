package com.billbuddy.web;

import com.billbuddy.model.Bill;
import com.billbuddy.service.BillService;
import com.billbuddy.util.FormatUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Recurring bills: create, edit, pause/resume, mark paid, delete. */
@RestController
@RequestMapping("/api/recurring-bills")
public class BillController {

    private final BillService billService;

    public BillController(BillService billService) {
        this.billService = billService;
    }

    public record BillRequest(
            @NotBlank(message = "Bill name is required.") String billName,
            String category,
            @NotNull(message = "Amount is required.")
            @DecimalMin(value = "0.01", message = "Amount must be greater than zero.") BigDecimal amount,
            @NotBlank(message = "Frequency is required.")
            @Pattern(regexp = "WEEKLY|MONTHLY|YEARLY", message = "Frequency must be WEEKLY, MONTHLY or YEARLY.")
            String frequency,
            @NotBlank(message = "Next due date is required.") String nextDueDate,
            String paymentMethod,
            boolean autoGenerate,
            String notes,
            @Pattern(regexp = "ACTIVE|PAUSED|CANCELLED", message = "Status must be ACTIVE, PAUSED or CANCELLED.")
            String status
    ) {
    }

    public record MarkPaidRequest(String paidDate) {
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> list() throws SQLException {
        List<Bill> bills = billService.getAllBills();
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal active = BigDecimal.ZERO;
        for (Bill bill : bills) {
            rows.add(toRow(bill));
            if (bill.isActive()) {
                active = active.add(bill.getAmount());
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("bills", rows);
        data.put("total", rows.size());
        data.put("activeTotal", active);
        data.put("monthlyRecurring", billService.getMonthlyRecurringTotal());
        data.put("suggestions", billService.suggestExpenseCategories());
        return ApiResponse.ok(data);
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> create(@Valid @RequestBody BillRequest request)
            throws SQLException {
        int id = billService.addBill(request.billName(), request.category(), request.amount(),
                request.frequency(), request.nextDueDate(), request.paymentMethod(),
                request.autoGenerate(), request.notes());
        return ApiResponse.created(toRow(billService.requireBill(id)), "Recurring bill created.");
    }

    @PutMapping("/{id}")
    public ResponseEntity<Map<String, Object>> update(@PathVariable int id,
                                                      @Valid @RequestBody BillRequest request)
            throws SQLException {
        billService.updateBill(id, request.billName(), request.category(), request.amount(),
                request.frequency(), request.nextDueDate(), request.paymentMethod(),
                request.autoGenerate(), request.notes(), request.status());
        return ApiResponse.ok(toRow(billService.requireBill(id)));
    }

    @PostMapping("/{id}/pay")
    public ResponseEntity<Map<String, Object>> markPaid(@PathVariable int id,
                                                        @RequestBody(required = false) MarkPaidRequest request)
            throws SQLException {
        Bill bill = billService.markPaid(id, request == null ? null : request.paidDate());
        Map<String, Object> data = toRow(bill);
        data.put("message", "Marked as paid. Next due " + FormatUtils.prettyDate(bill.getNextDueDate()) + ".");
        return ApiResponse.ok(data);
    }

    @PostMapping("/{id}/pause")
    public ResponseEntity<Map<String, Object>> pause(@PathVariable int id) throws SQLException {
        return ApiResponse.ok(toRow(billService.setStatus(id, "PAUSED")));
    }

    @PostMapping("/{id}/resume")
    public ResponseEntity<Map<String, Object>> resume(@PathVariable int id) throws SQLException {
        return ApiResponse.ok(toRow(billService.setStatus(id, "ACTIVE")));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, Object>> delete(@PathVariable int id) throws SQLException {
        billService.deleteBill(id);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("deleted", id);
        return ApiResponse.ok(data);
    }

    private Map<String, Object> toRow(Bill bill) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("billId", bill.getBillId());
        row.put("billName", bill.getBillName());
        row.put("category", bill.getCategory());
        row.put("amount", bill.getAmount());
        row.put("formatted", FormatUtils.currency(bill.getAmount()));
        row.put("frequency", bill.getFrequency());
        row.put("dueDate", bill.getNextDueDate() != null ? bill.getNextDueDate() : bill.getDueDate());
        row.put("prettyDueDate", FormatUtils.prettyDate(
                bill.getNextDueDate() != null ? bill.getNextDueDate() : bill.getDueDate()));
        row.put("lastPaidDate", bill.getLastPaidDate());
        row.put("status", bill.getStatus());
        row.put("paymentMethod", bill.getPaymentMethod());
        row.put("autoGenerate", bill.isAutoGenerate());
        row.put("notes", bill.getNotes());
        row.put("daysUntilDue", daysUntil(bill));
        return row;
    }

    private Long daysUntil(Bill bill) {
        String due = bill.getNextDueDate() != null ? bill.getNextDueDate() : bill.getDueDate();
        if (due == null) {
            return null;
        }
        try {
            return java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(),
                    java.time.LocalDate.parse(due));
        } catch (RuntimeException e) {
            return null;
        }
    }
}
