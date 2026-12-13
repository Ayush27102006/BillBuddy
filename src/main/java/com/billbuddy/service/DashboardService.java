package com.billbuddy.service;

import com.billbuddy.dao.DashboardDAO;
import com.billbuddy.dao.InvoiceDAO;
import com.billbuddy.dao.PaymentDAO;
import com.billbuddy.dao.TransactionDAO;
import com.billbuddy.exception.BusinessException;
import com.billbuddy.model.Invoice;
import com.billbuddy.model.Payment;
import com.billbuddy.model.Reminder;
import com.billbuddy.model.Transaction;
import com.billbuddy.util.FormatUtils;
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
 * Builds the dashboard payload.
 *
 * <p>Everything returned here is derived from SQL aggregates. The four summary
 * cards each get a comparison against the immediately preceding period of the
 * same length, so the trend arrows are real data rather than decoration.</p>
 */
public class DashboardService {

    private final DashboardDAO dashboardDAO = new DashboardDAO();
    private final TransactionDAO transactionDAO = new TransactionDAO();
    private final InvoiceDAO invoiceDAO = new InvoiceDAO();
    private final PaymentDAO paymentDAO = new PaymentDAO();

    /**
     * @param range  one of {@code this_month, last_month, this_quarter, this_year,
     *               last_30_days, last_90_days, all_time, custom}
     * @param from   custom start (only when {@code range = custom})
     * @param to     custom end
     */
    public Map<String, Object> build(String range, String from, String to) throws SQLException {
        LocalDate[] current = resolveRange(range, from, to);
        LocalDate[] previous = previousPeriod(current[0], current[1]);

        BigDecimal income = dashboardDAO.totalIncome(current[0], current[1]);
        BigDecimal expense = dashboardDAO.totalExpense(current[0], current[1]);
        BigDecimal net = income.subtract(expense);
        BigDecimal invoiceRevenue = dashboardDAO.invoicePaymentsBetween(current[0], current[1]);
        BigDecimal outstanding = dashboardDAO.outstandingTotal();

        BigDecimal prevIncome = dashboardDAO.totalIncome(previous[0], previous[1]);
        BigDecimal prevExpense = dashboardDAO.totalExpense(previous[0], previous[1]);
        BigDecimal prevNet = prevIncome.subtract(prevExpense);
        BigDecimal prevInvoiceRevenue = dashboardDAO.invoicePaymentsBetween(previous[0], previous[1]);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("range", range == null ? "this_month" : range);
        payload.put("from", current[0].toString());
        payload.put("to", current[1].toString());
        payload.put("previousFrom", previous[0].toString());
        payload.put("previousTo", previous[1].toString());

        // ---- Four summary cards ---------------------------------------
        List<Map<String, Object>> cards = new ArrayList<>();
        cards.add(card("Total Income", income, prevIncome, "income", "arrow-down-left"));
        cards.add(card("Total Expenses", expense, prevExpense, "expense", "arrow-up-right"));
        cards.add(card("Net Cash Flow", net, prevNet, net.compareTo(BigDecimal.ZERO) >= 0 ? "income" : "expense",
                "activity"));
        cards.add(card("Outstanding", outstanding, null, "warning", "clock"));
        payload.put("cards", cards);

        payload.put("income", income);
        payload.put("expense", expense);
        payload.put("net", net);
        payload.put("invoiceRevenue", invoiceRevenue);
        payload.put("previousInvoiceRevenue", prevInvoiceRevenue);
        payload.put("outstanding", outstanding);
        payload.put("invoiceRevenueChange", FormatUtils.percentChange(prevInvoiceRevenue, invoiceRevenue));
        payload.put("savingsRate", income.compareTo(BigDecimal.ZERO) == 0 ? 0
                : net.divide(income, 4, RoundingMode.HALF_UP).multiply(BigDecimal.valueOf(100))
                     .setScale(1, RoundingMode.HALF_UP));

        // ---- Charts ---------------------------------------------------
        payload.put("incomeVsExpense", incomeVsExpense(current[0], current[1]));
        payload.put("expenseByCategory", categorySeries("EXPENSE", current[0], current[1]));
        payload.put("incomeByCategory", categorySeries("INCOME", current[0], current[1]));
        payload.put("cashFlow", cashFlow(current[0], current[1]));
        payload.put("dailyTrend", dailyTrend(current[0], current[1]));

        // ---- Lists ----------------------------------------------------
        payload.put("recentTransactions", recentTransactions(8));
        payload.put("recentInvoices", recentInvoices(5));
        payload.put("recentPayments", recentPayments(5));
        payload.put("overdueInvoices", overdueInvoices(5));
        payload.put("upcomingInvoices", upcomingInvoices(7, 5));
        payload.put("reminders", reminders(6));
        payload.put("invoiceStatusCounts", invoiceDAO.countByStatus());

        // ---- Small KPI strip ------------------------------------------
        Map<String, Object> kpis = new LinkedHashMap<>();
        kpis.put("customers", dashboardDAO.countCustomers());
        kpis.put("transactions", dashboardDAO.countTransactions());
        kpis.put("invoices", invoiceDAO.countAll());
        kpis.put("outstandingInvoices", dashboardDAO.countInvoices("status IN ('UNPAID','PARTIALLY_PAID')"));
        kpis.put("paidInvoices", dashboardDAO.countInvoices("status = 'PAID'"));
        kpis.put("unreadReminders", new ReminderService().countUnread());
        payload.put("kpis", kpis);

        return payload;
    }

    // ------------------------------------------------------------------
    // Cards
    // ------------------------------------------------------------------

    private Map<String, Object> card(String label, BigDecimal value, BigDecimal previous,
                                     String tone, String icon) {
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("label", label);
        card.put("value", value);
        card.put("formatted", FormatUtils.currency(value));
        if (previous != null) {
            double change = FormatUtils.percentChange(previous, value);
            card.put("change", change);
            card.put("direction", change > 0 ? "up" : change < 0 ? "down" : "flat");
            card.put("previous", previous);
        }
        card.put("tone", tone);
        card.put("icon", icon);
        return card;
    }

    // ------------------------------------------------------------------
    // Chart series
    // ------------------------------------------------------------------

    /** Grouped bars: one pair per bucket of the selected range. */
    private Map<String, Object> incomeVsExpense(LocalDate from, LocalDate to) throws SQLException {
        Map<String, BigDecimal[]> totals;
        List<String> labels = new ArrayList<>();
        long days = java.time.temporal.ChronoUnit.DAYS.between(from, to);

        if (days <= 45) {
            totals = transactionDAO.getDailyTotals(from, to);
            for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
                labels.add(d.toString());
            }
        } else {
            totals = transactionDAO.getMonthlyTotals(from.getYear());
            for (int m = 1; m <= 12; m++) {
                labels.add(String.format("%02d", m));
            }
        }

        List<BigDecimal> income = new ArrayList<>();
        List<BigDecimal> expense = new ArrayList<>();
        for (String label : labels) {
            BigDecimal[] values = totals.get(label);
            income.add(values == null ? BigDecimal.ZERO : values[0]);
            expense.add(values == null ? BigDecimal.ZERO : values[1]);
        }

        Map<String, Object> series = new LinkedHashMap<>();
        series.put("labels", labels);
        series.put("income", income);
        series.put("expense", expense);
        series.put("granularity", days <= 45 ? "day" : "month");
        return series;
    }

    private Map<String, Object> categorySeries(String type, LocalDate from, LocalDate to) throws SQLException {
        List<String> labels = new ArrayList<>();
        List<BigDecimal> values = new ArrayList<>();
        List<String> colors = new ArrayList<>();
        for (Object[] row : dashboardDAO.categoryTotals(type, from, to)) {
            labels.add((String) row[0]);
            colors.add((String) row[1]);
            values.add((BigDecimal) row[2]);
        }
        Map<String, Object> series = new LinkedHashMap<>();
        series.put("labels", labels);
        series.put("values", values);
        series.put("colors", colors);
        return series;
    }

    /** Twelve month rolling net cash flow (income minus expense). */
    private Map<String, Object> cashFlow(LocalDate from, LocalDate to) throws SQLException {
        int year = to.getYear();
        Map<String, BigDecimal[]> totals = transactionDAO.getMonthlyTotals(year);
        List<String> labels = new ArrayList<>();
        List<BigDecimal> net = new ArrayList<>();
        for (int m = 1; m <= 12; m++) {
            BigDecimal[] values = totals.get(String.format("%02d", m));
            BigDecimal inc = values == null ? BigDecimal.ZERO : values[0];
            BigDecimal exp = values == null ? BigDecimal.ZERO : values[1];
            labels.add(YearMonth.of(year, m).getMonth()
                    .getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH));
            net.add(inc.subtract(exp));
        }
        Map<String, Object> series = new LinkedHashMap<>();
        series.put("labels", labels);
        series.put("net", net);
        series.put("year", year);
        return series;
    }

    private Map<String, Object> dailyTrend(LocalDate from, LocalDate to) throws SQLException {
        Map<String, BigDecimal[]> totals = transactionDAO.getDailyTotals(from, to);
        List<String> labels = new ArrayList<>();
        List<BigDecimal> income = new ArrayList<>();
        List<BigDecimal> expense = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            BigDecimal[] values = totals.get(d.toString());
            labels.add(d.toString());
            income.add(values == null ? BigDecimal.ZERO : values[0]);
            expense.add(values == null ? BigDecimal.ZERO : values[1]);
            if (labels.size() > 120) {
                break;
            }
        }
        Map<String, Object> series = new LinkedHashMap<>();
        series.put("labels", labels);
        series.put("income", income);
        series.put("expense", expense);
        return series;
    }

    // ------------------------------------------------------------------
    // Lists
    // ------------------------------------------------------------------

    private List<Map<String, Object>> recentTransactions(int limit) throws SQLException {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Transaction t : transactionDAO.getRecentTransactions(limit)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("transactionId", t.getTransactionId());
            row.put("description", t.getDescription());
            row.put("category", t.getCategoryName());
            row.put("color", t.getCategoryColor());
            row.put("type", t.getTransactionType());
            row.put("amount", t.getAmount());
            row.put("formatted", (t.isIncome() ? "+ " : "− ") + FormatUtils.currency(t.getAmount()));
            row.put("date", t.getTransactionDate());
            row.put("prettyDate", FormatUtils.prettyDate(t.getTransactionDate()));
            row.put("paymentMethod", t.getPaymentMethod());
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> recentInvoices(int limit) throws SQLException {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Invoice invoice : invoiceDAO.getRecentInvoices(limit)) {
            rows.add(invoiceRow(invoice));
        }
        return rows;
    }

    private List<Map<String, Object>> recentPayments(int limit) throws SQLException {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Payment p : paymentDAO.getRecentPayments(limit)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("paymentId", p.getPaymentId());
            row.put("invoiceId", p.getInvoiceId());
            row.put("invoiceNumber", p.getInvoiceNumber());
            row.put("customer", p.getCustomerName());
            row.put("amount", p.getAmount());
            row.put("formatted", FormatUtils.currency(p.getAmount()));
            row.put("method", p.getPaymentMethod());
            row.put("date", p.getPaymentDate());
            row.put("prettyDate", FormatUtils.prettyDate(p.getPaymentDate()));
            rows.add(row);
        }
        return rows;
    }

    private List<Map<String, Object>> overdueInvoices(int limit) throws SQLException {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Invoice invoice : invoiceDAO.getOverdueInvoices(limit)) {
            rows.add(invoiceRow(invoice));
        }
        return rows;
    }

    private List<Map<String, Object>> upcomingInvoices(int days, int limit) throws SQLException {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Invoice invoice : invoiceDAO.getUpcomingInvoices(days, limit)) {
            rows.add(invoiceRow(invoice));
        }
        return rows;
    }

    private Map<String, Object> invoiceRow(Invoice invoice) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("invoiceId", invoice.getInvoiceId());
        row.put("invoiceNumber", invoice.getInvoiceNumber());
        row.put("customer", invoice.getCustomerName());
        row.put("total", invoice.getTotalAmount());
        row.put("formatted", FormatUtils.currency(invoice.getTotalAmount()));
        row.put("outstanding", invoice.getOutstandingBalance());
        row.put("status", invoice.getEffectiveStatus());
        row.put("invoiceDate", invoice.getInvoiceDate());
        row.put("dueDate", invoice.getDueDate());
        row.put("prettyDueDate", FormatUtils.prettyDate(invoice.getDueDate()));
        row.put("overdue", invoice.isOverdue());
        return row;
    }

    private List<Map<String, Object>> reminders(int limit) throws SQLException {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Reminder reminder : new ReminderService().getReminders(limit)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("reminderId", reminder.getReminderId());
            row.put("type", reminder.getReminderType());
            row.put("title", reminder.getTitle());
            row.put("message", reminder.getMessage());
            row.put("date", reminder.getReminderDate());
            row.put("prettyDate", FormatUtils.prettyDate(reminder.getReminderDate()));
            row.put("link", reminder.getLink());
            row.put("read", reminder.isRead());
            row.put("amount", reminder.getAmount());
            rows.add(row);
        }
        return rows;
    }

    // ------------------------------------------------------------------
    // Range helpers
    // ------------------------------------------------------------------

    /** Resolves the requested range into an inclusive [start, end] pair. */
    public static LocalDate[] resolveRange(String range, String from, String to) {
        LocalDate today = LocalDate.now();
        String key = range == null || range.isBlank() ? "this_month" : range.trim().toLowerCase();
        return switch (key) {
            case "today" -> new LocalDate[]{today, today};
            case "last_7_days", "last7" -> new LocalDate[]{today.minusDays(6), today};
            case "last_30_days", "last30", "monthly" -> new LocalDate[]{today.minusDays(29), today};
            case "last_90_days", "last90" -> new LocalDate[]{today.minusDays(89), today};
            case "this_quarter" -> new LocalDate[]{
                    today.withMonth(((today.getMonthValue() - 1) / 3) * 3 + 1).withDayOfMonth(1), today};
            case "this_year", "yearly" -> new LocalDate[]{today.withDayOfYear(1), today};
            case "last_month" -> {
                YearMonth last = YearMonth.from(today).minusMonths(1);
                yield new LocalDate[]{last.atDay(1), last.atEndOfMonth()};
            }
            case "last_year" -> new LocalDate[]{
                    today.minusYears(1).withDayOfYear(1), today.minusYears(1).withMonth(12).withDayOfMonth(31)};
            case "all_time" -> new LocalDate[]{LocalDate.of(2000, 1, 1), today};
            case "custom" -> {
                if (!InputValidator.isValidDate(from) || !InputValidator.isValidDate(to)) {
                    throw new BusinessException("Pick a valid From and To date for a custom range.");
                }
                LocalDate start = LocalDate.parse(from);
                LocalDate end = LocalDate.parse(to);
                if (start.isAfter(end)) {
                    throw new BusinessException("The From date cannot be after the To date.");
                }
                yield new LocalDate[]{start, end};
            }
            default -> new LocalDate[]{today.withDayOfMonth(1), today};   // this_month
        };
    }

    /** The same-length window immediately before {@code current}. */
    public static LocalDate[] previousPeriod(LocalDate from, LocalDate to) {
        long days = java.time.temporal.ChronoUnit.DAYS.between(from, to) + 1;
        LocalDate previousEnd = from.minusDays(1);
        LocalDate previousStart = previousEnd.minusDays(days - 1);
        return new LocalDate[]{previousStart, previousEnd};
    }
}
