package com.billbuddy.config;

import com.billbuddy.service.AuthService;
import com.billbuddy.service.BillService;
import com.billbuddy.service.CategoryService;
import com.billbuddy.service.CustomerService;
import com.billbuddy.service.DashboardService;
import com.billbuddy.service.InvoiceService;
import com.billbuddy.service.PaymentService;
import com.billbuddy.service.ReminderService;
import com.billbuddy.service.ReportService;
import com.billbuddy.service.TransactionService;
import com.billbuddy.service.UserService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring wiring for the service layer.
 *
 * <p>The services are deliberately plain Java classes with no framework
 * annotations: the console application constructs them with {@code new}, and the
 * web application declares them as beans here. One implementation, two entry
 * points — no duplicated business logic.</p>
 */
@Configuration
public class ServiceConfig {

    @Bean
    public CustomerService customerService() {
        return new CustomerService();
    }

    @Bean
    public CategoryService categoryService() {
        return new CategoryService();
    }

    @Bean
    public TransactionService transactionService() {
        return new TransactionService();
    }

    @Bean
    public InvoiceService invoiceService() {
        return new InvoiceService();
    }

    @Bean
    public PaymentService paymentService() {
        return new PaymentService();
    }

    @Bean
    public ReportService reportService() {
        return new ReportService();
    }

    @Bean
    public AuthService authService() {
        return new AuthService();
    }

    @Bean
    public UserService userService() {
        return new UserService();
    }

    @Bean
    public BillService billService() {
        return new BillService();
    }

    @Bean
    public ReminderService reminderService() {
        return new ReminderService();
    }

    @Bean
    public DashboardService dashboardService() {
        return new DashboardService();
    }
}
