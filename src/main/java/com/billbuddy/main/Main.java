package com.billbuddy.main;

import com.billbuddy.model.*;
import com.billbuddy.service.*;
import com.billbuddy.util.ConsoleUtils;
import com.billbuddy.util.DBConnection;
import com.billbuddy.util.FileExportUtil;
import java.io.IOException;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    private static final Scanner scanner = new Scanner(System.in);
    private static final CustomerService customerService = new CustomerService();
    private static final CategoryService categoryService = new CategoryService();
    private static final TransactionService transactionService = new TransactionService();
    private static final InvoiceService invoiceService = new InvoiceService();
    private static final PaymentService paymentService = new PaymentService();
    private static final ReportService reportService = new ReportService();

    public static void main(String[] args) {
        System.out.println("\nBILLBUDDY");
        System.out.println("Personal Finance Management System");
        System.out.println("Connecting to database...");

        final boolean[] connected = {false};
        Thread dbThread = new Thread(() -> connected[0] = DBConnection.testConnection());
        dbThread.start();
        try {
            dbThread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        if (!connected[0]) {
            System.out.println("ERROR: Cannot connect to the database.");
            System.exit(1);
        }
        System.out.println("Database connected successfully.");

        boolean running = true;
        while (running) {
            System.out.println("\nMAIN MENU");
            System.out.println("1. Customer Management");
            System.out.println("2. Income Management");
            System.out.println("3. Expense Management");
            System.out.println("4. Category Management");
            System.out.println("5. Invoice Management");
            System.out.println("6. Payment Management");
            System.out.println("7. Financial Reports");
            System.out.println("8. Transaction History");
            System.out.println("9. Exit");
            int choice = ConsoleUtils.readMenuChoice(scanner, "Enter your choice: ");
            switch (choice) {
                case 1 -> customerMenu();
                case 2 -> transactionMenu("INCOME");
                case 3 -> transactionMenu("EXPENSE");
                case 4 -> categoryMenu();
                case 5 -> invoiceMenu();
                case 6 -> paymentMenu();
                case 7 -> reportsMenu();
                case 8 -> transactionHistoryMenu();
                case 9 -> running = false;
                default -> ConsoleUtils.printError("Invalid choice. Enter 1 to 9.");
            }
        }
        System.out.println("Thank you for using BillBuddy. Goodbye.");
        scanner.close();
    }

    private static void customerMenu() {
        while (true) {
            ConsoleUtils.printHeader("CUSTOMER MANAGEMENT");
            System.out.println("1. Add Customer\n2. View All Customers\n3. Search by ID\n4. Search by Name\n5. Update Customer\n6. Delete Customer\n0. Back");
            int choice = ConsoleUtils.readMenuChoice(scanner, "Enter choice: ");
            if (choice == 0) return;
            switch (choice) {
                case 1 -> addCustomer();
                case 2 -> viewAllCustomers();
                case 3 -> searchCustomerById();
                case 4 -> searchCustomerByName();
                case 5 -> updateCustomer();
                case 6 -> deleteCustomer();
                default -> ConsoleUtils.printError("Invalid choice.");
            }
        }
    }

    private static void addCustomer() {
        try {
            String name = ConsoleUtils.readString(scanner, "Full Name: ");
            String email = ConsoleUtils.readString(scanner, "Email: ");
            String phone = ConsoleUtils.readString(scanner, "Phone: ");
            String address = ConsoleUtils.readString(scanner, "Address: ");
            int id = customerService.addCustomer(name, email, phone, address);
            ConsoleUtils.printSuccess("Customer added. ID: " + id);
        } catch (IllegalArgumentException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void viewAllCustomers() {
        try {
            List<Customer> customers = customerService.getAllCustomers();
            if (customers.isEmpty()) {
                ConsoleUtils.printInfo("No customers found.");
            } else {
                System.out.printf("%-5s %-20s %-25s %-13s%n", "ID", "NAME", "EMAIL", "PHONE");
                for (Customer c : customers) {
                    System.out.printf("%-5d %-20s %-25s %-13s%n", c.getCustomerId(), c.getName(), c.getEmail(), c.getPhone());
                }
            }
        } catch (SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void searchCustomerById() {
        try {
            int id = ConsoleUtils.readInt(scanner, "Enter Customer ID: ");
            Customer c = customerService.getCustomerById(id);
            if (c == null) ConsoleUtils.printError("Customer not found.");
            else System.out.println("ID: " + c.getCustomerId() + " Name: " + c.getName() + " Email: " + c.getEmail() + " Phone: " + c.getPhone() + " Address: " + c.getAddress());
        } catch (IllegalArgumentException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void searchCustomerByName() {
        try {
            List<Customer> results = customerService.searchByName(ConsoleUtils.readString(scanner, "Enter name: "));
            if (results.isEmpty()) ConsoleUtils.printInfo("No customers found.");
            else for (Customer c : results) System.out.printf("%-5d %-20s %-25s %-13s%n", c.getCustomerId(), c.getName(), c.getEmail(), c.getPhone());
        } catch (IllegalArgumentException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void updateCustomer() {
        try {
            int id = ConsoleUtils.readInt(scanner, "Enter Customer ID: ");
            Customer c = customerService.getCustomerById(id);
            if (c == null) {
                ConsoleUtils.printError("Customer not found.");
                ConsoleUtils.pressEnterToContinue(scanner);
                return;
            }
            System.out.println("Press Enter to keep existing value.");
            String name = ConsoleUtils.readOptionalString(scanner, "Full Name [" + c.getName() + "]: ");
            String email = ConsoleUtils.readOptionalString(scanner, "Email [" + c.getEmail() + "]: ");
            String phone = ConsoleUtils.readOptionalString(scanner, "Phone [" + c.getPhone() + "]: ");
            String address = ConsoleUtils.readOptionalString(scanner, "Address [" + c.getAddress() + "]: ");
            boolean ok = customerService.updateCustomer(id,
                    name.isEmpty() ? c.getName() : name,
                    email.isEmpty() ? c.getEmail() : email,
                    phone.isEmpty() ? c.getPhone() : phone,
                    address.isEmpty() ? c.getAddress() : address);
            ConsoleUtils.printSuccess(ok ? "Customer updated." : "Update failed.");
        } catch (IllegalArgumentException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void deleteCustomer() {
        try {
            int id = ConsoleUtils.readInt(scanner, "Enter Customer ID: ");
            Customer c = customerService.getCustomerById(id);
            if (c == null) {
                ConsoleUtils.printError("Customer not found.");
            } else if (ConsoleUtils.readYesNo(scanner, "Delete " + c.getName() + "?")) {
                ConsoleUtils.printSuccess(customerService.deleteCustomer(id) ? "Customer deleted." : "Deletion failed.");
            }
        } catch (IllegalArgumentException | IllegalStateException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void transactionMenu(String type) {
        while (true) {
            ConsoleUtils.printHeader(type + " MANAGEMENT");
            System.out.println("1. Add " + type + "\n2. View All\n3. Filter by Category\n4. Filter by Date\n5. Update\n6. Delete\n7. Total Summary\n0. Back");
            int choice = ConsoleUtils.readMenuChoice(scanner, "Enter choice: ");
            if (choice == 0) return;
            switch (choice) {
                case 1 -> addTransaction(type);
                case 2 -> viewTransactions(type);
                case 3 -> filterTransactionsByCategory(type);
                case 4 -> filterTransactionsByDate(type);
                case 5 -> updateTransaction(type);
                case 6 -> deleteTransaction(type);
                case 7 -> showTotalSummary(type);
                default -> ConsoleUtils.printError("Invalid choice.");
            }
        }
    }

    private static void addTransaction(String type) {
        try {
            List<Category> cats = categoryService.getCategoriesByType(type);
            if (cats.isEmpty()) {
                ConsoleUtils.printError("No categories found.");
                ConsoleUtils.pressEnterToContinue(scanner);
                return;
            }
            for (Category c : cats) System.out.printf("%-3d %s%n", c.getCategoryId(), c.getCategoryName());
            int catId = ConsoleUtils.readInt(scanner, "Category ID: ");
            BigDecimal amount = ConsoleUtils.readAmount(scanner, "Amount: ");
            String desc = ConsoleUtils.readOptionalString(scanner, "Description: ");
            String date = ConsoleUtils.readDate(scanner, "Date (yyyy-MM-dd): ");
            int id = transactionService.addTransaction(catId, type, amount, desc, date);
            ConsoleUtils.printSuccess(type + " recorded. ID: " + id);
        } catch (IllegalArgumentException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void viewTransactions(String type) {
        try {
            List<Transaction> list = type.equals("INCOME") ? transactionService.getIncomeTransactions() : transactionService.getExpenseTransactions();
            printTransactionList(list);
        } catch (SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void filterTransactionsByCategory(String type) {
        try {
            List<Category> cats = categoryService.getCategoriesByType(type);
            for (Category c : cats) System.out.printf("%-3d %s%n", c.getCategoryId(), c.getCategoryName());
            int catId = ConsoleUtils.readInt(scanner, "Category ID: ");
            printTransactionList(transactionService.getTransactionsByCategory(type, catId));
        } catch (IllegalArgumentException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void filterTransactionsByDate(String type) {
        try {
            String from = ConsoleUtils.readDate(scanner, "From Date (yyyy-MM-dd): ");
            String to = ConsoleUtils.readDate(scanner, "To Date (yyyy-MM-dd): ");
            printTransactionList(transactionService.getTransactionsByDateRange(type, from, to));
        } catch (IllegalArgumentException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void printTransactionList(List<Transaction> list) {
        if (list.isEmpty()) {
            ConsoleUtils.printInfo("No records found.");
            return;
        }
        System.out.printf("%-5s %-12s %-20s %-14s %s%n", "ID", "DATE", "CATEGORY", "AMOUNT", "DESCRIPTION");
        BigDecimal total = BigDecimal.ZERO;
        for (Transaction t : list) {
            System.out.printf("%-5d %-12s %-20s %-14s %s%n", t.getTransactionId(), t.getTransactionDate(), t.getCategoryName(), ConsoleUtils.formatCurrency(t.getAmount()), t.getDescription() != null ? t.getDescription() : "");
            total = total.add(t.getAmount());
        }
        System.out.println("TOTAL: " + ConsoleUtils.formatCurrency(total));
    }

    private static void updateTransaction(String type) {
        try {
            int id = ConsoleUtils.readInt(scanner, "Record ID: ");
            Transaction t = transactionService.getTransactionById(id);
            if (t == null || !t.getTransactionType().equalsIgnoreCase(type)) {
                ConsoleUtils.printError("Record not found.");
                ConsoleUtils.pressEnterToContinue(scanner);
                return;
            }
            for (Category c : categoryService.getCategoriesByType(type)) System.out.printf("%-3d %s%n", c.getCategoryId(), c.getCategoryName());
            int catId = ConsoleUtils.readInt(scanner, "Category ID: ");
            BigDecimal amount = ConsoleUtils.readAmount(scanner, "Amount: ");
            String desc = ConsoleUtils.readOptionalString(scanner, "Description: ");
            String date = ConsoleUtils.readDate(scanner, "Date (yyyy-MM-dd): ");
            boolean ok = transactionService.updateTransaction(id, catId, amount, desc.isEmpty() ? t.getDescription() : desc, date);
            ConsoleUtils.printSuccess(ok ? "Record updated." : "Update failed.");
        } catch (IllegalArgumentException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void deleteTransaction(String type) {
        try {
            int id = ConsoleUtils.readInt(scanner, "Record ID: ");
            Transaction t = transactionService.getTransactionById(id);
            if (t == null || !t.getTransactionType().equalsIgnoreCase(type)) {
                ConsoleUtils.printError("Record not found.");
            } else if (ConsoleUtils.readYesNo(scanner, "Delete record " + id + "?")) {
                ConsoleUtils.printSuccess(transactionService.deleteTransaction(id) ? "Record deleted." : "Deletion failed.");
            }
        } catch (IllegalArgumentException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void showTotalSummary(String type) {
        try {
            BigDecimal total = type.equals("INCOME") ? transactionService.getTotalIncome() : transactionService.getTotalExpenses();
            System.out.println("Total " + type + ": " + ConsoleUtils.formatCurrency(total));
        } catch (SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void categoryMenu() {
        while (true) {
            ConsoleUtils.printHeader("CATEGORY MANAGEMENT");
            System.out.println("1. Add Category\n2. View All\n3. View Income\n4. View Expense\n5. Update\n6. Delete\n0. Back");
            int choice = ConsoleUtils.readMenuChoice(scanner, "Enter choice: ");
            if (choice == 0) return;
            switch (choice) {
                case 1 -> addCategory();
                case 2 -> viewCategories(null);
                case 3 -> viewCategories("INCOME");
                case 4 -> viewCategories("EXPENSE");
                case 5 -> updateCategory();
                case 6 -> deleteCategory();
                default -> ConsoleUtils.printError("Invalid choice.");
            }
        }
    }

    private static void addCategory() {
        try {
            String name = ConsoleUtils.readString(scanner, "Category Name: ");
            int typeChoice = ConsoleUtils.readMenuChoice(scanner, "Type (1. INCOME  2. EXPENSE): ");
            String type = typeChoice == 1 ? "INCOME" : typeChoice == 2 ? "EXPENSE" : null;
            if (type == null) ConsoleUtils.printError("Invalid type.");
            else ConsoleUtils.printSuccess("Category added. ID: " + categoryService.addCategory(name, type));
        } catch (IllegalArgumentException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void viewCategories(String type) {
        try {
            List<Category> cats = type == null ? categoryService.getAllCategories() : categoryService.getCategoriesByType(type);
            System.out.printf("%-5s %-25s %-10s%n", "ID", "CATEGORY NAME", "TYPE");
            for (Category c : cats) System.out.printf("%-5d %-25s %-10s%n", c.getCategoryId(), c.getCategoryName(), c.getCategoryType());
        } catch (IllegalArgumentException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void updateCategory() {
        try {
            int id = ConsoleUtils.readInt(scanner, "Category ID: ");
            if (categoryService.getCategoryById(id) == null) {
                ConsoleUtils.printError("Category not found.");
                ConsoleUtils.pressEnterToContinue(scanner);
                return;
            }
            String name = ConsoleUtils.readString(scanner, "New Name: ");
            int typeChoice = ConsoleUtils.readMenuChoice(scanner, "Type (1. INCOME  2. EXPENSE): ");
            String type = typeChoice == 1 ? "INCOME" : typeChoice == 2 ? "EXPENSE" : null;
            if (type == null) ConsoleUtils.printError("Invalid type.");
            else ConsoleUtils.printSuccess(categoryService.updateCategory(id, name, type) ? "Category updated." : "Update failed.");
        } catch (IllegalArgumentException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void deleteCategory() {
        try {
            int id = ConsoleUtils.readInt(scanner, "Category ID: ");
            Category c = categoryService.getCategoryById(id);
            if (c == null) ConsoleUtils.printError("Category not found.");
            else if (ConsoleUtils.readYesNo(scanner, "Delete " + c.getCategoryName() + "?")) {
                ConsoleUtils.printSuccess(categoryService.deleteCategory(id) ? "Category deleted." : "Deletion failed.");
            }
        } catch (IllegalArgumentException | IllegalStateException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void invoiceMenu() {
        while (true) {
            ConsoleUtils.printHeader("INVOICE MANAGEMENT");
            System.out.println("1. Create Invoice\n2. View All\n3. View Details by ID\n4. Search by Number\n5. View by Customer\n6. Cancel Invoice\n0. Back");
            int choice = ConsoleUtils.readMenuChoice(scanner, "Enter choice: ");
            if (choice == 0) return;
            switch (choice) {
                case 1 -> createInvoice();
                case 2 -> viewAllInvoices();
                case 3 -> viewInvoiceDetails();
                case 4 -> searchInvoiceByNumber();
                case 5 -> viewInvoicesByCustomer();
                case 6 -> cancelInvoice();
                default -> ConsoleUtils.printError("Invalid choice.");
            }
        }
    }

    private static void createInvoice() {
        try {
            List<Customer> customers = customerService.getAllCustomers();
            if (customers.isEmpty()) {
                ConsoleUtils.printError("No customers found.");
                ConsoleUtils.pressEnterToContinue(scanner);
                return;
            }
            for (Customer c : customers) System.out.printf("%-4d %s%n", c.getCustomerId(), c.getName());
            int customerId = ConsoleUtils.readInt(scanner, "Customer ID: ");
            List<InvoiceItem> items = new ArrayList<>();
            while (true) {
                System.out.print("Item Name (or 0 to finish): ");
                String itemName = scanner.nextLine().trim();
                if (itemName.equals("0") || itemName.isEmpty()) {
                    if (items.isEmpty()) { ConsoleUtils.printError("Add at least one item."); continue; }
                    break;
                }
                int qty = ConsoleUtils.readInt(scanner, "Quantity: ");
                BigDecimal price = ConsoleUtils.readAmount(scanner, "Unit Price: ");
                items.add(new InvoiceItem(0, itemName, qty, price));
            }
            BigDecimal discount = ConsoleUtils.readNonNegativeAmount(scanner, "Discount [0]: ");
            BigDecimal gst = ConsoleUtils.readNonNegativeAmount(scanner, "GST [0]: ");
            String invDate = ConsoleUtils.readDate(scanner, "Invoice Date (yyyy-MM-dd): ");
            String dueDate = ConsoleUtils.readDate(scanner, "Due Date (yyyy-MM-dd): ");
            int invoiceId = invoiceService.createInvoice(customerId, items, discount, gst, invDate, dueDate);
            Invoice created = invoiceService.getInvoiceById(invoiceId);
            ConsoleUtils.printSuccess("Invoice created. Number: " + (created != null ? created.getInvoiceNumber() : invoiceId));
        } catch (IllegalArgumentException | IllegalStateException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void viewAllInvoices() {
        try {
            List<Invoice> invoices = invoiceService.getAllInvoices();
            if (invoices.isEmpty()) ConsoleUtils.printInfo("No invoices found.");
            else {
                System.out.printf("%-5s %-15s %-20s %-14s %-14s %-15s%n", "ID", "INV NO.", "CUSTOMER", "TOTAL", "PAID", "STATUS");
                for (Invoice inv : invoices) {
                    System.out.printf("%-5d %-15s %-20s %-14s %-14s %-15s%n", inv.getInvoiceId(), inv.getInvoiceNumber(), inv.getCustomerName(), ConsoleUtils.formatCurrency(inv.getTotalAmount()), ConsoleUtils.formatCurrency(inv.getAmountPaid()), inv.getStatus());
                }
            }
        } catch (SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void viewInvoiceDetails() {
        try {
            Invoice inv = invoiceService.getInvoiceById(ConsoleUtils.readInt(scanner, "Invoice ID: "));
            if (inv == null) ConsoleUtils.printError("Invoice not found.");
            else printInvoiceDetails(inv);
        } catch (SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void searchInvoiceByNumber() {
        try {
            Invoice inv = invoiceService.getInvoiceByNumber(ConsoleUtils.readString(scanner, "Invoice Number: "));
            if (inv == null) ConsoleUtils.printError("Invoice not found.");
            else printInvoiceDetails(inv);
        } catch (SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void viewInvoicesByCustomer() {
        try {
            List<Invoice> invoices = invoiceService.getInvoicesByCustomer(ConsoleUtils.readInt(scanner, "Customer ID: "));
            if (invoices.isEmpty()) ConsoleUtils.printInfo("No invoices found.");
            else for (Invoice inv : invoices) System.out.printf("%-5d %-15s %-14s %-14s %-15s%n", inv.getInvoiceId(), inv.getInvoiceNumber(), ConsoleUtils.formatCurrency(inv.getTotalAmount()), ConsoleUtils.formatCurrency(inv.getAmountPaid()), inv.getStatus());
        } catch (SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void cancelInvoice() {
        try {
            int id = ConsoleUtils.readInt(scanner, "Invoice ID to cancel: ");
            Invoice inv = invoiceService.getInvoiceById(id);
            if (inv == null) ConsoleUtils.printError("Invoice not found.");
            else if (ConsoleUtils.readYesNo(scanner, "Cancel " + inv.getInvoiceNumber() + "?")) {
                ConsoleUtils.printSuccess(invoiceService.cancelInvoice(id) ? "Invoice cancelled." : "Cancellation failed.");
            }
        } catch (IllegalArgumentException | IllegalStateException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void printInvoiceDetails(Invoice inv) {
        System.out.println("Invoice: " + inv.getInvoiceNumber() + " Customer: " + inv.getCustomerName() + " Status: " + inv.getStatus());
        System.out.println("Date: " + inv.getInvoiceDate() + " Due: " + inv.getDueDate());
        for (InvoiceItem item : inv.getItems()) {
            System.out.printf("%-25s %-5d %-12s %-12s%n", item.getItemName(), item.getQuantity(), ConsoleUtils.formatCurrency(item.getUnitPrice()), ConsoleUtils.formatCurrency(item.getSubtotal()));
        }
        System.out.println("Subtotal: " + ConsoleUtils.formatCurrency(inv.getSubtotal()) + " Discount: " + ConsoleUtils.formatCurrency(inv.getDiscount()) + " GST: " + ConsoleUtils.formatCurrency(inv.getGstAmount()));
        System.out.println("Total: " + ConsoleUtils.formatCurrency(inv.getTotalAmount()) + " Paid: " + ConsoleUtils.formatCurrency(inv.getAmountPaid()) + " Balance: " + ConsoleUtils.formatCurrency(inv.getOutstandingBalance()));
    }

    private static void paymentMenu() {
        while (true) {
            ConsoleUtils.printHeader("PAYMENT MANAGEMENT");
            System.out.println("1. Record Payment\n2. View Payments for Invoice\n3. View All Payments\n0. Back");
            int choice = ConsoleUtils.readMenuChoice(scanner, "Enter choice: ");
            if (choice == 0) return;
            switch (choice) {
                case 1 -> recordPayment();
                case 2 -> viewPaymentsForInvoice();
                case 3 -> viewAllPayments();
                default -> ConsoleUtils.printError("Invalid choice.");
            }
        }
    }

    private static void recordPayment() {
        try {
            int invoiceId = ConsoleUtils.readInt(scanner, "Invoice ID: ");
            Invoice inv = invoiceService.getInvoiceById(invoiceId);
            if (inv == null) {
                ConsoleUtils.printError("Invoice not found.");
                ConsoleUtils.pressEnterToContinue(scanner);
                return;
            }
            System.out.println("Total: " + ConsoleUtils.formatCurrency(inv.getTotalAmount()) + " Balance: " + ConsoleUtils.formatCurrency(inv.getOutstandingBalance()) + " Status: " + inv.getStatus());
            BigDecimal amount = ConsoleUtils.readAmount(scanner, "Payment Amount: ");
            int methodChoice = ConsoleUtils.readMenuChoice(scanner, "Method (1.CASH 2.UPI 3.CARD 4.BANK_TRANSFER): ");
            String method = switch (methodChoice) {
                case 2 -> "UPI";
                case 3 -> "CARD";
                case 4 -> "BANK_TRANSFER";
                default -> "CASH";
            };
            String date = ConsoleUtils.readDate(scanner, "Payment Date (yyyy-MM-dd): ");
            int paymentId = paymentService.recordPayment(invoiceId, amount, method, date);
            ConsoleUtils.printSuccess("Payment recorded. ID: " + paymentId);
        } catch (IllegalArgumentException | IllegalStateException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void viewPaymentsForInvoice() {
        try {
            List<Payment> list = paymentService.getPaymentsForInvoice(ConsoleUtils.readInt(scanner, "Invoice ID: "));
            if (list.isEmpty()) ConsoleUtils.printInfo("No payments found.");
            else for (Payment p : list) System.out.printf("%-5d %-12s %-14s %-15s%n", p.getPaymentId(), p.getPaymentDate(), ConsoleUtils.formatCurrency(p.getAmount()), p.getPaymentMethod());
        } catch (SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void viewAllPayments() {
        try {
            List<Payment> list = paymentService.getAllPayments();
            if (list.isEmpty()) ConsoleUtils.printInfo("No payments found.");
            else for (Payment p : list) System.out.printf("%-5d %-15s %-12s %-14s %-15s%n", p.getPaymentId(), p.getInvoiceNumber(), p.getPaymentDate(), ConsoleUtils.formatCurrency(p.getAmount()), p.getPaymentMethod());
        } catch (SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void reportsMenu() {
        while (true) {
            ConsoleUtils.printHeader("FINANCIAL REPORTS");
            System.out.println("1. Personal Summary\n2. Monthly Income\n3. Monthly Expense\n4. Yearly Income\n5. Yearly Expense\n6. Category Wise Expense\n7. Category Wise Income\n8. Invoice Revenue Summary\n0. Back");
            int choice = ConsoleUtils.readMenuChoice(scanner, "Enter choice: ");
            if (choice == 0) return;
            switch (choice) {
                case 1 -> personalFinanceSummary();
                case 2 -> monthlyReport("INCOME");
                case 3 -> monthlyReport("EXPENSE");
                case 4 -> yearlyReport("INCOME");
                case 5 -> yearlyReport("EXPENSE");
                case 6 -> categoryWiseReport("EXPENSE");
                case 7 -> categoryWiseReport("INCOME");
                case 8 -> invoiceRevenueSummary();
                default -> ConsoleUtils.printError("Invalid choice.");
            }
        }
    }

    private static void personalFinanceSummary() {
        try {
            System.out.println("Total Income: " + ConsoleUtils.formatCurrency(reportService.getTotalIncome()));
            System.out.println("Total Expenses: " + ConsoleUtils.formatCurrency(reportService.getTotalExpenses()));
            System.out.println("Net Balance: " + ConsoleUtils.formatCurrency(reportService.getNetBalance()));
        } catch (SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void monthlyReport(String type) {
        try {
            int year = ConsoleUtils.readInt(scanner, "Year: ");
            int month = ConsoleUtils.readInt(scanner, "Month (1 to 12): ");
            if (month < 1 || month > 12) ConsoleUtils.printError("Invalid month.");
            else {
                printTransactionList(transactionService.getTransactionsByMonth(type, year, month));
            }
        } catch (IllegalArgumentException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void yearlyReport(String type) {
        try {
            int year = ConsoleUtils.readInt(scanner, "Year: ");
            String[] months = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};
            BigDecimal total = BigDecimal.ZERO;
            for (int m = 1; m <= 12; m++) {
                BigDecimal val = type.equals("INCOME") ? reportService.getMonthlyIncome(year, m) : reportService.getMonthlyExpenses(year, m);
                System.out.printf("%-6s %s%n", months[m - 1], ConsoleUtils.formatCurrency(val));
                total = total.add(val);
            }
            System.out.println("TOTAL: " + ConsoleUtils.formatCurrency(total));
        } catch (SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void categoryWiseReport(String type) {
        try {
            List<Object[]> rows = type.equals("EXPENSE") ? reportService.getCategoryWiseExpenses() : reportService.getCategoryWiseIncome();
            for (Object[] r : rows) System.out.printf("%-25s %s%n", r[0], ConsoleUtils.formatCurrency((BigDecimal) r[1]));
        } catch (SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void invoiceRevenueSummary() {
        try {
            System.out.println("Total Invoice Value: " + ConsoleUtils.formatCurrency(reportService.getTotalInvoiceValue()));
            System.out.println("Total Received: " + ConsoleUtils.formatCurrency(reportService.getTotalInvoicePaymentsReceived()));
            System.out.println("Outstanding Balance: " + ConsoleUtils.formatCurrency(reportService.getTotalOutstandingBalance()));
        } catch (SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void transactionHistoryMenu() {
        while (true) {
            ConsoleUtils.printHeader("TRANSACTION HISTORY");
            System.out.println("1. View All Transactions\n2. View by Date Range\n3. Export Transactions to CSV\n0. Back");
            int choice = ConsoleUtils.readMenuChoice(scanner, "Enter choice: ");
            if (choice == 0) return;
            switch (choice) {
                case 1 -> viewAllHistory();
                case 2 -> viewHistoryByDate();
                case 3 -> exportHistoryToCsv();
                default -> ConsoleUtils.printError("Invalid choice.");
            }
        }
    }

    private static void viewAllHistory() {
        try {
            printTransactionList(transactionService.getAllTransactions());
        } catch (SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void viewHistoryByDate() {
        try {
            String from = ConsoleUtils.readDate(scanner, "From Date (yyyy-MM-dd): ");
            String to = ConsoleUtils.readDate(scanner, "To Date (yyyy-MM-dd): ");
            List<Transaction> all = new ArrayList<>(transactionService.getTransactionsByDateRange("INCOME", from, to));
            all.addAll(transactionService.getTransactionsByDateRange("EXPENSE", from, to));
            all.sort(null);
            printTransactionList(all);
        } catch (IllegalArgumentException | SQLException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }

    private static void exportHistoryToCsv() {
        try {
            List<Transaction> list = transactionService.getAllTransactions();
            if (list.isEmpty()) ConsoleUtils.printInfo("No transactions to export.");
            else {
                FileExportUtil.exportTransactionsToCsv(list, "transactions_export.csv");
                ConsoleUtils.printSuccess("Exported " + list.size() + " records to transactions_export.csv");
            }
        } catch (SQLException | IOException e) {
            ConsoleUtils.printError(e.getMessage());
        }
        ConsoleUtils.pressEnterToContinue(scanner);
    }
}
