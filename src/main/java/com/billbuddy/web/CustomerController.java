package com.billbuddy.web;

import com.billbuddy.dao.InvoiceDAO;
import com.billbuddy.exception.BusinessException;
import com.billbuddy.model.Customer;
import com.billbuddy.model.Invoice;
import com.billbuddy.model.Payment;
import com.billbuddy.service.CustomerService;
import com.billbuddy.service.InvoiceService;
import com.billbuddy.service.PaymentService;
import com.billbuddy.util.FormatUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Customer CRUD, profile view, history and CSV export. */
@RestController
@RequestMapping("/api/customers")
public class CustomerController {

    private final CustomerService customerService;
    private final InvoiceService invoiceService;
    private final PaymentService paymentService;

    public CustomerController(CustomerService customerService, InvoiceService invoiceService,
                              PaymentService paymentService) {
        this.customerService = customerService;
        this.invoiceService = invoiceService;
        this.paymentService = paymentService;
    }

    public record CustomerRequest(
            @NotBlank(message = "Customer name is required.") String name,
            @NotBlank(message = "Email is required.")
            @Email(message = "Enter a valid email address.") String email,
            @NotBlank(message = "Phone is required.")
            @Pattern(regexp = "^[6-9]\\d{9}$", message = "Enter a valid 10-digit Indian mobile number.") String phone,
            @NotBlank(message = "Address is required.") String address
    ) {
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> list(@RequestParam(required = false) String search,
                                                    @RequestParam(defaultValue = "name") String sort,
                                                    @RequestParam(defaultValue = "asc") String dir)
            throws SQLException {
        List<Customer> customers = (search == null || search.isBlank())
                ? customerService.getCustomersSorted(sort, dir)
                : customerService.searchByName(search);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Customer customer : customers) {
            rows.add(toRow(customer));
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("customers", rows);
        data.put("total", rows.size());
        data.put("sort", sort);
        data.put("dir", dir);
        return ApiResponse.ok(data);
    }

    @GetMapping("/{id}")
    public ResponseEntity<Map<String, Object>> get(@PathVariable int id) throws SQLException {
        Customer customer = customerService.requireCustomer(id);
        Map<String, Object> data = toRow(customer);
        List<Map<String, Object>> invoices = new ArrayList<>();
        for (Invoice invoice : invoiceService.getInvoicesByCustomer(id)) {
            invoices.add(invoiceRow(invoice));
        }
        data.put("invoices", invoices);
        return ApiResponse.ok(data);
    }

    /** Aggregated history: invoices, payments and lifetime totals for one customer. */
    @GetMapping("/{id}/history")
    public ResponseEntity<Map<String, Object>> history(@PathVariable int id) throws SQLException {
        Customer customer = customerService.requireCustomer(id);
        List<Invoice> invoices = invoiceService.getInvoicesByCustomer(id);

        BigDecimal billed = BigDecimal.ZERO;
        BigDecimal received = BigDecimal.ZERO;
        List<Map<String, Object>> invoiceRows = new ArrayList<>();
        List<Map<String, Object>> paymentRows = new ArrayList<>();

        for (Invoice invoice : invoices) {
            if (!invoice.isCancelled()) {
                billed = billed.add(invoice.getTotalAmount());
            }
            received = received.add(invoice.getAmountPaid());
            invoiceRows.add(invoiceRow(invoice));
            for (Payment payment : paymentService.getPaymentsForInvoice(invoice.getInvoiceId())) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("paymentId", payment.getPaymentId());
                row.put("invoiceNumber", invoice.getInvoiceNumber());
                row.put("amount", payment.getAmount());
                row.put("formatted", FormatUtils.currency(payment.getAmount()));
                row.put("method", payment.getPaymentMethod());
                row.put("date", payment.getPaymentDate());
                row.put("prettyDate", FormatUtils.prettyDate(payment.getPaymentDate()));
                paymentRows.add(row);
            }
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("customer", toRow(customer));
        data.put("invoices", invoiceRows);
        data.put("payments", paymentRows);
        data.put("billed", billed);
        data.put("received", received);
        data.put("outstanding", customerService.getOutstandingBalance(id));
        data.put("invoiceCount", invoices.size());
        return ApiResponse.ok(data);
    }

    @PostMapping
    public ResponseEntity<Map<String, Object>> create(@Valid @RequestBody CustomerRequest request)
            throws SQLException {
        int id = customerService.addCustomer(request.name(), request.email(), request.phone(), request.address());
        return ApiResponse.created(toRow(customerService.requireCustomer(id)), "Customer added.");
    }

    @PutMapping("/{id}")
    public ResponseEntity<Map<String, Object>> update(@PathVariable int id,
                                                      @Valid @RequestBody CustomerRequest request)
            throws SQLException {
        customerService.updateCustomer(id, request.name(), request.email(), request.phone(), request.address());
        return ApiResponse.ok(toRow(customerService.requireCustomer(id)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, Object>> delete(@PathVariable int id) throws SQLException {
        customerService.deleteCustomer(id);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("deleted", id);
        return ApiResponse.ok(data);
    }

    /** CSV export of the customer list, honouring the current search. */
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String search) throws SQLException {
        List<Customer> customers = (search == null || search.isBlank())
                ? customerService.getCustomersSorted("name", "asc")
                : customerService.searchByName(search);
        StringBuilder csv = new StringBuilder();
        csv.append("Customer ID,Name,Email,Phone,Address,Invoices,Outstanding,Created\n");
        for (Customer customer : customers) {
            csv.append(customer.getCustomerId()).append(',')
               .append(FormatUtils.csv(customer.getName())).append(',')
               .append(FormatUtils.csv(customer.getEmail())).append(',')
               .append(FormatUtils.csv(customer.getPhone())).append(',')
               .append(FormatUtils.csv(customer.getAddress())).append(',')
               .append(customer.getInvoiceCount()).append(',')
               .append(customer.getOutstanding()).append(',')
               .append(FormatUtils.csv(customer.getCreatedAt())).append('\n');
        }
        return csvResponse(csv.toString(), "billbuddy-customers.csv");
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private Map<String, Object> toRow(Customer customer) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("customerId", customer.getCustomerId());
        row.put("name", customer.getName());
        row.put("email", customer.getEmail());
        row.put("phone", customer.getPhone());
        row.put("address", customer.getAddress());
        row.put("createdAt", customer.getCreatedAt());
        row.put("invoiceCount", customer.getInvoiceCount());
        row.put("outstanding", customer.getOutstanding());
        row.put("outstandingFormatted", FormatUtils.currency(customer.getOutstanding()));
        row.put("initials", initials(customer.getName()));
        return row;
    }

    private Map<String, Object> invoiceRow(Invoice invoice) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("invoiceId", invoice.getInvoiceId());
        row.put("invoiceNumber", invoice.getInvoiceNumber());
        row.put("total", invoice.getTotalAmount());
        row.put("formatted", FormatUtils.currency(invoice.getTotalAmount()));
        row.put("amountPaid", invoice.getAmountPaid());
        row.put("outstanding", invoice.getOutstandingBalance());
        row.put("status", invoice.getEffectiveStatus());
        row.put("invoiceDate", invoice.getInvoiceDate());
        row.put("dueDate", invoice.getDueDate());
        return row;
    }

    static String initials(String name) {
        if (name == null || name.isBlank()) {
            return "?";
        }
        String[] parts = name.trim().split("\\s+");
        String first = parts[0].substring(0, 1);
        String second = parts.length > 1 ? parts[parts.length - 1].substring(0, 1) : "";
        return (first + second).toUpperCase();
    }

    static ResponseEntity<byte[]> csvResponse(String body, String filename) {
        byte[] bytes = ("\uFEFF" + body).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(bytes);
    }
}
