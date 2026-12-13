package com.billbuddy.service;

import com.billbuddy.dao.DashboardDAO;
import com.billbuddy.dao.InvoiceDAO;
import com.billbuddy.dao.PaymentDAO;
import com.billbuddy.dao.TransactionDAO;
import com.billbuddy.exception.BusinessException;
import com.billbuddy.util.InputValidator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reporting calculations.
 *
 * <p>Kept as a thin orchestration layer over the DAOs: every number here comes
 * from a real SQL aggregate, never from a hard-coded value. The web report page
 * and the console report menu call the same methods.</p>
 */
public class ReportService {

    private final TransactionDAO transactionDAO = new TransactionDAO();
    private final InvoiceDAO invoiceDAO = new InvoiceDAO();
    private final PaymentDAO paymentDAO = new PaymentDAO();
    private final DashboardDAO dashboardDAO = new DashboardDAO();

    // ------------------------------------------------------------------
    // Console-compatible API (unchanged signatures)
    // ------------------------------------------------------------------

    public BigDecimal getTotalIncome() throws SQLException {
        return transactionDAO.getTotalByType("INCOME");
    }

    public BigDecimal getTotalExpenses() throws SQLException {
        return transactionDAO.getTotalByType("EXPENSE");
    }

    public BigDecimal getNetBalance() throws SQLException {
        return getTotalIncome().subtract(getTotalExpenses());
    }

    public BigDecimal getMonthlyIncome(int year, int month) throws SQLException {
        return transactionDAO.getTotalByTypeAndMonth("INCOME", year, month);
    }

    public BigDecimal getMonthlyExpenses(int year, int month) throws SQLException {
        return transactionDAO.getTotalByTypeAndMonth("EXPENSE", year, month);
    }

    public BigDecimal getYearlyIncome(int year) throws SQLException {
        BigDecimal total = BigDecimal.ZERO;
        for (int month = 1; month <= 12; month++) {
            total = total.add(transactionDAO.getTotalByTypeAndMonth("INCOME", year, month));
        }
        return total;
    }

    public BigDecimal getYearlyExpenses(int year) throws SQLException {
        BigDecimal total = BigDecimal.ZERO;
        for (int month = 1; month <= 12; month++) {
            total = total.add(transactionDAO.getTotalByTypeAndMonth("EXPENSE", year, month));
        }
        return total;
    }

    public List<Object[]> getCategoryWiseExpenses() throws SQLException {
        return transactionDAO.getCategoryWiseSummary("EXPENSE");
    }

    public List<Object[]> getCategoryWiseIncome() throws SQLException {
        return transactionDAO.getCategoryWiseSummary("INCOME");
    }

    public BigDecimal getTotalInvoiceValue() throws SQLException {
        return invoiceDAO.getTotalInvoiceValue();
    }

    public BigDecimal getTotalInvoicePaymentsReceived() throws SQLException {
        return invoiceDAO.getTotalPaymentsReceived();
    }

    public BigDecimal getTotalOutstandingBalance() throws SQLException {
        return invoiceDAO.getTotalOutstanding();
    }

    // ------------------------------------------------------------------
    // Date-range reporting (website)
    // ------------------------------------------------------------------

    /** Resolves a period keyword (daily/weekly/monthly/yearly) into a date range. */
    public LocalDate[] resolvePeriod(String period, String from, String to) {
        LocalDate today = LocalDate.now();
        String key = period == null ? "monthly" : period.trim().toLowerCase();
        if ("custom".equals(key)) {
            if (!InputValidator.isValidDate(from) || !InputValidator.isValidDate(to)) {
                throw new BusinessException("Custom reports need a valid From and To date.");
            }
            LocalDate start = LocalDate.parse(from);
            LocalDate end = LocalDate.parse(to);
            if (start.isAfter(end)) {
                throw new BusinessException("The From date cannot be after the To date.");
            }
            return new LocalDate[]{start, end};
        }
        return switch (key) {
            case "daily", "today" -> new LocalDate[]{today, today};
            case "weekly", "week" -> new LocalDate[]{today.minusDays(6), today};
            case "yearly", "year", "annual" -> new LocalDate[]{today.withDayOfYear(1), today};
            default -> new LocalDate[]{today.withDayOfMonth(1), today};
        };
    }

    /**
     * The headline numbers for a period.
     *
     * <p>Personal ledger income and invoice payments are reported separately on
     * purpose: counting a settled invoice as personal income as well would
     * double count the same money.</p>
     */
    public Map<String, Object> summary(LocalDate from, LocalDate to) throws SQLException {
        BigDecimal income = dashboardDAO.totalIncome(from, to);
        BigDecimal expense = dashboardDAO.totalExpense(from, to);
        BigDecimal invoiceRevenue = dashboardDAO.invoicePaymentsBetween(from, to);
        BigDecimal net = income.subtract(expense);
        BigDecimal invoiced = invoiceDAO.getInvoicedBetween(from, to);
        BigDecimal outstanding = dashboardDAO.outstandingTotal();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("from", from.toString());
        summary.put("to", to.toString());
        summary.put("income", income);
        summary.put("expense", expense);
        summary.put("net", net);
        summary.put("invoiceRevenue", invoiceRevenue);
        summary.put("invoiced", invoiced);
        summary.put("outstanding", outstanding);
        summary.put("savingsRate", income.compareTo(BigDecimal.ZERO) == 0 ? 0
                : net.divide(income, 4, RoundingMode.HALF_UP)
                     .multiply(BigDecimal.valueOf(100))
                     .setScale(1, RoundingMode.HALF_UP));
        summary.put("transactionCount", dashboardDAO.countTransactions());
        summary.put("customerCount", dashboardDAO.countCustomers());
        return summary;
    }

    /** Month-by-month income, expense and net for a year (chart series). */
    public Map<String, Object> yearlySeries(int year) throws SQLException {
        Map<String, BigDecimal[]> totals = transactionDAO.getMonthlyTotals(year);
        List<String> labels = new ArrayList<>();
        List<BigDecimal> income = new ArrayList<>();
        List<BigDecimal> expense = new ArrayList<>();
        List<BigDecimal> net = new ArrayList<>();

        for (int month = 1; month <= 12; month++) {
            String key = String.format("%02d", month);   // the DAO keys months 01..12
            BigDecimal[] values = totals.get(key);
            BigDecimal inc = values == null ? BigDecimal.ZERO : values[0];
            BigDecimal exp = values == null ? BigDecimal.ZERO : values[1];
            labels.add(YearMonth.of(year, month).getMonth()
                    .getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH));
            income.add(inc);
            expense.add(exp);
            net.add(inc.subtract(exp));
        }

        Map<String, Object> series = new LinkedHashMap<>();
        series.put("labels", labels);
        series.put("income", income);
        series.put("expense", expense);
        series.put("net", net);
        series.put("year", year);
        return series;
    }

    /** Day-by-day income/expense for a range, used by the daily report. */
    public Map<String, Object> dailySeries(LocalDate from, LocalDate to) throws SQLException {
        Map<String, BigDecimal[]> totals = transactionDAO.getDailyTotals(from, to);
        List<String> labels = new ArrayList<>();
        List<BigDecimal> income = new ArrayList<>();
        List<BigDecimal> expense = new ArrayList<>();

        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            BigDecimal[] values = totals.get(day.toString());
            labels.add(day.toString());
            income.add(values == null ? BigDecimal.ZERO : values[0]);
            expense.add(values == null ? BigDecimal.ZERO : values[1]);
            if (labels.size() > 400) {
                break;   // guard against an accidental decade-long range
            }
        }

        Map<String, Object> series = new LinkedHashMap<>();
        series.put("labels", labels);
        series.put("income", income);
        series.put("expense", expense);
        return series;
    }

    /** Category breakdown with percentage share of the period total. */
    public List<Map<String, Object>> categoryBreakdown(String type, LocalDate from, LocalDate to)
            throws SQLException {
        String normalised = "INCOME".equalsIgnoreCase(type) ? "INCOME" : "EXPENSE";
        List<Object[]> rows = transactionDAO.getCategoryWiseSummary(normalised);
        BigDecimal total = rows.stream()
                .map(row -> (BigDecimal) row[1])
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<Map<String, Object>> result = new ArrayList<>();
        for (Object[] row : rows) {
            BigDecimal amount = (BigDecimal) row[1];
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("category", row[0]);
            entry.put("amount", amount);
            entry.put("count", row[2]);
            entry.put("color", row[3]);
            entry.put("share", total.compareTo(BigDecimal.ZERO) == 0 ? 0
                    : amount.divide(total, 4, RoundingMode.HALF_UP)
                            .multiply(BigDecimal.valueOf(100))
                            .setScale(1, RoundingMode.HALF_UP));
            result.add(entry);
        }
        return result;
    }

    /** Invoice status counts for the outstanding report. */
    public Map<String, Integer> invoiceStatusCounts() throws SQLException {
        return invoiceDAO.countByStatus();
    }

    /** Payment method distribution. */
    public List<Map<String, Object>> paymentBreakdown() throws SQLException {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object[] row : paymentDAO.getTotalsByMethod()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("method", row[0]);
            entry.put("total", row[1]);
            entry.put("count", row[2]);
            result.add(entry);
        }
        return result;
    }

    /** Customer-wise report rows (billed / received / outstanding). */
    public List<Map<String, Object>> customerWiseReport() throws SQLException {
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

    /** Rows for the "Aging" style outstanding report. */
    public Map<String, Object> outstandingReport() throws SQLException {
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("totalOutstanding", dashboardDAO.outstandingTotal());
        report.put("invoices", invoiceDAO.search(null, null, null, null, null).stream()
                .filter(inv -> !inv.isCancelled() && !inv.isPaid())
                .filter(inv -> inv.getOutstandingBalance().compareTo(BigDecimal.ZERO) > 0)
                .toList());
        return report;
    }

    /** A plain CSV body for the reports export. */
    public String summaryCsv(LocalDate from, LocalDate to) throws SQLException {
        Map<String, Object> summary = summary(from, to);
        StringBuilder csv = new StringBuilder();
        csv.append("Metric,Value\n");
        csv.append("From,").append(com.billbuddy.util.FormatUtils.csv(summary.get("from").toString())).append('\n');
        csv.append("To,").append(com.billbuddy.util.FormatUtils.csv(summary.get("to").toString())).append('\n');
        csv.append("Total Income,").append(summary.get("income")).append('\n');
        csv.append("Total Expense,").append(summary.get("expense")).append('\n');
        csv.append("Net Cash Flow,").append(summary.get("net")).append('\n');
        csv.append("Invoice Revenue,").append(summary.get("invoiceRevenue")).append('\n');
        csv.append("Outstanding,").append(summary.get("outstanding")).append('\n');
        csv.append("Savings Rate (%),").append(summary.get("savingsRate")).append('\n');
        return csv.toString();
    }
}
