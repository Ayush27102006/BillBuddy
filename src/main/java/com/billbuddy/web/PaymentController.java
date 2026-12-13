package com.billbuddy.web;

import com.billbuddy.model.Payment;
import com.billbuddy.service.PaymentService;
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

/** Records and lists invoice payments (partial and full). */
@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    public record PaymentRequest(
            @NotNull(message = "Invoice is required.") Integer invoiceId,
            @NotNull(message = "Amount is required.")
            @DecimalMin(value = "0.01", message = "Amount must be greater than zero.") BigDecimal amount,
            @NotBlank(message = "Payment method is required.")
            @Pattern(regexp = "CASH|UPI|CARD|DEBIT_CARD|CREDIT_CARD|BANK_TRANSFER",
                    message = "Choose a valid payment method.") String paymentMethod,
            @NotBlank(message = "Payment date is required.") String paymentDate,
            String referenceNumber,
            String notes
    ) {
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> list(@RequestParam(required = false) String method,
                                                    @RequestParam(required = false) String from,
                                                    @RequestParam(required = false) String to,
                                                    @RequestParam(required = false) String search)
            throws SQLException {
        List<Payment> payments = paymentService.search(method, from, to, search);
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (Payment payment : payments) {
            rows.add(toRow(payment));
            total = total.add(payment.getAmount());
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("payments", rows);
        data.put("total", rows.size());
        data.put("totalAmount", total);
        data.put("totalFormatted", FormatUtils.currency(total));
        data.put("byMethod", paymentService.getTotalsByMethod());
        data.put("countByMethod", paymentService.getCountsByMethod());
        return ApiResponse.ok(data);
    }

    @GetMapping("/{id}")
    public ResponseEntity<Map<String, Object>> get(@PathVariable int id) throws SQLException {
        return ApiResponse.ok(toRow(paymentService.getPaymentById(id)));
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> create(@Valid @RequestBody PaymentRequest request)
            throws SQLException {
        int id = paymentService.recordPayment(request.invoiceId(), request.amount(), request.paymentMethod(),
                request.paymentDate(), request.referenceNumber(), request.notes());
        Payment payment = paymentService.getPaymentById(id);
        return ApiResponse.created(toRow(payment), "Payment recorded.");
    }

    /** Receipt data for the printable receipt dialog. */
    @GetMapping("/{id}/receipt")
    public ResponseEntity<Map<String, Object>> receipt(@PathVariable int id) throws SQLException {
        Payment payment = paymentService.getPaymentById(id);
        Map<String, Object> data = toRow(payment);
        data.put("receiptNumber", "RCPT-" + String.format("%05d", payment.getPaymentId()));
        return ApiResponse.ok(data);
    }

    static Map<String, Object> toRow(Payment payment) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("paymentId", payment.getPaymentId());
        row.put("invoiceId", payment.getInvoiceId());
        row.put("invoiceNumber", payment.getInvoiceNumber());
        row.put("customer", payment.getCustomerName());
        row.put("amount", payment.getAmount());
        row.put("formatted", FormatUtils.currency(payment.getAmount()));
        row.put("method", payment.getPaymentMethod());
        row.put("reference", payment.getReferenceNumber());
        row.put("date", payment.getPaymentDate());
        row.put("prettyDate", FormatUtils.prettyDate(payment.getPaymentDate()));
        row.put("notes", payment.getNotes());
        return row;
    }
}
