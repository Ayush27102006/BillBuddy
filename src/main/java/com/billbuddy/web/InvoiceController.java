package com.billbuddy.web;

import com.billbuddy.model.Invoice;
import com.billbuddy.model.InvoiceItem;
import com.billbuddy.model.Payment;
import com.billbuddy.service.InvoiceService;
import com.billbuddy.service.PaymentService;
import com.billbuddy.util.FormatUtils;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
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

/** Invoice creation, editing, preview data, status changes and payments. */
@RestController
@RequestMapping("/api/invoices")
public class InvoiceController {

    private final InvoiceService invoiceService;
    private final PaymentService paymentService;

    public InvoiceController(InvoiceService invoiceService, PaymentService paymentService) {
        this.invoiceService = invoiceService;
        this.paymentService = paymentService;
    }

    public record ItemRequest(
            @NotBlank(message = "Every line item needs a description.") String itemName,
            @Min(value = 1, message = "Quantity must be at least 1.") int quantity,
            @NotNull(message = "Unit price is required.")
            @DecimalMin(value = "0.01", message = "Unit price must be greater than zero.") BigDecimal unitPrice
    ) {
    }

    public record InvoiceRequest(
            @NotNull(message = "Choose a customer.") Integer customerId,
            @NotEmpty(message = "An invoice needs at least one line item.") List<ItemRequest> items,
            BigDecimal discount,
            BigDecimal gstPercent,
            @NotBlank(message = "Invoice date is required.") String invoiceDate,
            @NotBlank(message = "Due date is required.") String dueDate,
            String notes,
            @Pattern(regexp = "DRAFT|UNPAID", message = "Status must be DRAFT or UNPAID.") String status
    ) {
    }

    // ------------------------------------------------------------------
    // List / read
    // ------------------------------------------------------------------

    @GetMapping
    public ResponseEntity<Map<String, Object>> list(@RequestParam(required = false) String status,
                                                    @RequestParam(required = false) Integer customerId,
                                                    @RequestParam(required = false) String search,
                                                    @RequestParam(required = false) String from,
                                                    @RequestParam(required = false) String to)
            throws SQLException {
        List<Invoice> invoices = invoiceService.search(status, customerId, search, from, to);
        List<Map<String, Object>> rows = new ArrayList<>();
        BigDecimal totalValue = BigDecimal.ZERO;
        BigDecimal outstanding = BigDecimal.ZERO;
        for (Invoice invoice : invoices) {
            rows.add(toRow(invoice));
            if (!invoice.isCancelled()) {
                totalValue = totalValue.add(invoice.getTotalAmount());
            }
            outstanding = outstanding.add(invoice.getOutstandingBalance());
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("invoices", rows);
        data.put("total", rows.size());
        data.put("totalValue", totalValue);
        data.put("outstanding", outstanding);
        data.put("statusCounts", invoiceService.getStatusCounts());
        return ApiResponse.ok(data);
    }

    @GetMapping("/{id}")
    public ResponseEntity<Map<String, Object>> get(@PathVariable int id) throws SQLException {
        Invoice invoice = invoiceService.requireInvoice(id);
        Map<String, Object> data = toRow(invoice);
        List<Map<String, Object>> items = new ArrayList<>();
        for (InvoiceItem item : invoiceService.getItems(id)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("itemId", item.getItemId());
            row.put("itemName", item.getItemName());
            row.put("quantity", item.getQuantity());
            row.put("unitPrice", item.getUnitPrice());
            row.put("subtotal", item.getSubtotal());
            items.add(row);
        }
        data.put("items", items);
        List<Map<String, Object>> payments = new ArrayList<>();
        for (Payment payment : paymentService.getPaymentsForInvoice(id)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("paymentId", payment.getPaymentId());
            row.put("amount", payment.getAmount());
            row.put("method", payment.getPaymentMethod());
            row.put("reference", payment.getReferenceNumber());
            row.put("date", payment.getPaymentDate());
            row.put("prettyDate", FormatUtils.prettyDate(payment.getPaymentDate()));
            row.put("notes", payment.getNotes());
            payments.add(row);
        }
        data.put("payments", payments);
        return ApiResponse.ok(data);
    }

    /** Next invoice number for the create form, e.g. INV-0018. */
    @GetMapping("/next-number")
    public ResponseEntity<Map<String, Object>> nextNumber(@RequestParam(defaultValue = "INV") String prefix)
            throws SQLException {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("invoiceNumber", invoiceService.nextInvoiceNumber(prefix));
        return ApiResponse.ok(data);
    }

    // ------------------------------------------------------------------
    // Create / update / delete
    // ------------------------------------------------------------------

    @PostMapping
    public ResponseEntity<Map<String, Object>> create(@Valid @RequestBody InvoiceRequest request)
            throws SQLException {
        List<InvoiceItem> items = new ArrayList<>();
        for (ItemRequest item : request.items()) {
            items.add(new InvoiceItem(0, item.itemName(), item.quantity(), item.unitPrice()));
        }
        int id = invoiceService.createInvoice(request.customerId(), items, request.discount(),
                request.gstPercent(), null, request.invoiceDate(), request.dueDate(),
                request.notes(), request.status() == null ? "UNPAID" : request.status(), "INV");
        String label = "DRAFT".equalsIgnoreCase(request.status()) ? "Draft saved." : "Invoice created.";
        return ApiResponse.created(toRow(invoiceService.requireInvoice(id)), label);
    }

    @PutMapping("/{id}")
    public ResponseEntity<Map<String, Object>> update(@PathVariable int id,
                                                      @Valid @RequestBody InvoiceRequest request)
            throws SQLException {
        List<InvoiceItem> items = new ArrayList<>();
        for (ItemRequest item : request.items()) {
            items.add(new InvoiceItem(0, item.itemName(), item.quantity(), item.unitPrice()));
        }
        invoiceService.updateInvoice(id, request.customerId(), items, request.discount(),
                request.gstPercent(), request.invoiceDate(), request.dueDate(), request.notes());
        return ApiResponse.ok(toRow(invoiceService.requireInvoice(id)));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<Map<String, Object>> cancel(@PathVariable int id) throws SQLException {
        invoiceService.cancelInvoice(id);
        return ApiResponse.ok(toRow(invoiceService.requireInvoice(id)));
    }

    /** Moves a DRAFT invoice to UNPAID so it can receive payments. */
    @PostMapping("/{id}/finalise")
    public ResponseEntity<Map<String, Object>> finalise(@PathVariable int id) throws SQLException {
        invoiceService.finalise(id);
        return ApiResponse.ok(toRow(invoiceService.requireInvoice(id)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, Object>> delete(@PathVariable int id) throws SQLException {
        invoiceService.deleteInvoice(id);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("deleted", id);
        return ApiResponse.ok(data);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    static Map<String, Object> toRow(Invoice invoice) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("invoiceId", invoice.getInvoiceId());
        row.put("invoiceNumber", invoice.getInvoiceNumber());
        row.put("customerId", invoice.getCustomerId());
        row.put("customer", invoice.getCustomerName());
        row.put("customerEmail", invoice.getCustomerEmail());
        row.put("subtotal", invoice.getSubtotal());
        row.put("discount", invoice.getDiscount());
        row.put("gstPercent", invoice.getGstPercent());
        row.put("gstAmount", invoice.getGstAmount());
        row.put("total", invoice.getTotalAmount());
        row.put("formatted", FormatUtils.currency(invoice.getTotalAmount()));
        row.put("amountPaid", invoice.getAmountPaid());
        row.put("paidFormatted", FormatUtils.currency(invoice.getAmountPaid()));
        row.put("outstanding", invoice.getOutstandingBalance());
        row.put("outstandingFormatted", FormatUtils.currency(invoice.getOutstandingBalance()));
        row.put("invoiceDate", invoice.getInvoiceDate());
        row.put("prettyInvoiceDate", FormatUtils.prettyDate(invoice.getInvoiceDate()));
        row.put("dueDate", invoice.getDueDate());
        row.put("prettyDueDate", FormatUtils.prettyDate(invoice.getDueDate()));
        row.put("status", invoice.getEffectiveStatus());
        row.put("storedStatus", invoice.getStatus());
        row.put("overdue", invoice.isOverdue());
        row.put("notes", invoice.getNotes());
        return row;
    }
}
