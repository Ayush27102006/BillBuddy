package com.billbuddy.web;

import com.billbuddy.service.ReportService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/** Financial reports for daily / weekly / monthly / yearly / custom periods. */
@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    /**
     * Everything the reports page and the CSV/PDF buttons need, in one payload.
     */
    @GetMapping
    public ResponseEntity<Map<String, Object>> report(
            @RequestParam(defaultValue = "monthly") String period,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) Integer year) throws SQLException {
        LocalDate[] range = reportService.resolvePeriod(period, from, to);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("period", period);
        data.put("range", Map.of("from", range[0].toString(), "to", range[1].toString()));
        data.put("summary", reportService.summary(range[0], range[1]));
        data.put("daily", reportService.dailySeries(range[0], range[1]));
        data.put("yearly", reportService.yearlySeries(year == null ? LocalDate.now().getYear() : year));
        data.put("incomeCategories", reportService.categoryBreakdown("INCOME", range[0], range[1]));
        data.put("expenseCategories", reportService.categoryBreakdown("EXPENSE", range[0], range[1]));
        data.put("customers", reportService.customerWiseReport());
        data.put("payments", reportService.paymentBreakdown());
        data.put("invoiceStatus", reportService.invoiceStatusCounts());
        @SuppressWarnings("unchecked")
        java.util.List<com.billbuddy.model.Invoice> outstandingInvoices =
                (java.util.List<com.billbuddy.model.Invoice>) reportService.outstandingReport().get("invoices");
        java.util.List<Map<String, Object>> outstandingRows = new java.util.ArrayList<>();
        for (com.billbuddy.model.Invoice invoice : outstandingInvoices) {
            outstandingRows.add(InvoiceController.toRow(invoice));
        }
        data.put("outstanding", outstandingRows);
        data.put("totalOutstanding", reportService.getTotalOutstandingBalance());
        data.put("totalInvoiced", reportService.getTotalInvoiceValue());
        data.put("totalReceived", reportService.getTotalInvoicePaymentsReceived());
        return ApiResponse.ok(data);
    }

    /** CSV of the period summary (the PDF is produced in the browser). */
    @GetMapping("/export")
    public ResponseEntity<byte[]> export(
            @RequestParam(defaultValue = "monthly") String period,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) throws SQLException {
        LocalDate[] range = reportService.resolvePeriod(period, from, to);
        String csv = reportService.summaryCsv(range[0], range[1]);
        return CustomerController.csvResponse(csv,
                "billbuddy-report-" + range[0] + "-to-" + range[1] + ".csv");
    }
}
