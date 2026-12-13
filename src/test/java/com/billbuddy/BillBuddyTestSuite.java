package com.billbuddy;

import com.billbuddy.dao.*;
import com.billbuddy.model.*;
import com.billbuddy.service.*;
import com.billbuddy.util.DBConnection;
import com.billbuddy.util.InputValidator;

import java.math.BigDecimal;
import java.sql.*;
import java.util.*;

/**
 * BillBuddy End-to-End Test Suite
 * Tests every module with real database operations.
 * Run with: mvn exec:java -Dexec.mainClass="com.billbuddy.BillBuddyTestSuite"
 */
public class BillBuddyTestSuite {

    // ── Counters ──────────────────────────────────────────────────────────────
    private static int passed = 0;
    private static int failed = 0;
    private static final List<String> failures = new ArrayList<>();

    // ── Services ──────────────────────────────────────────────────────────────
    private static CustomerService    customerService;
    private static CategoryService    categoryService;
    private static TransactionService transactionService;
    private static InvoiceService     invoiceService;
    private static PaymentService     paymentService;
    private static ReportService      reportService;

    // ── Test-specific IDs (tracked between tests) ─────────────────────────────
    private static int testCustomerId   = -1;
    private static int testCategoryId   = -1;
    private static int testIncomeCatId  = -1;
    private static int testTransactionId = -1;
    private static int testInvoiceId    = -1;
    private static int testPaymentId    = -1;
    private static String testInvoiceNumber = "";

    public static void main(String[] args) {
        System.out.println("\n╔══════════════════════════════════════════════════════════════╗");
        System.out.println("║           BILLBUDDY - COMPLETE TEST SUITE                    ║");
        System.out.println("╚══════════════════════════════════════════════════════════════╝\n");

        // Initialize services
        customerService    = new CustomerService();
        categoryService    = new CategoryService();
        transactionService = new TransactionService();
        invoiceService     = new InvoiceService();
        paymentService     = new PaymentService();
        reportService      = new ReportService();

        // ── Run all test groups ───────────────────────────────────────────────
        section("1. DATABASE CONNECTION & TABLE VERIFICATION");
        testDatabaseConnection();
        testAllTablesExist();
        testDefaultCategoriesExist();

        section("2. INPUT VALIDATOR UNIT TESTS");
        testInputValidation();

        section("3. CUSTOMER MANAGEMENT");
        testAddCustomer();
        testViewAllCustomers();
        testSearchCustomerById();
        testSearchCustomerByName();
        testUpdateCustomer();
        testDuplicateEmailPrevented();

        section("4. CATEGORY MANAGEMENT");
        testAddCategory();
        testViewAllCategories();
        testUpdateCategory();
        testDeleteUnusedCategory();
        testDuplicateCategoryPrevented();

        section("5. INCOME MANAGEMENT");
        testAddIncome();
        testViewIncomeTransactions();
        testFilterIncomeByCategory();
        testFilterIncomeByDateRange();
        testCalculateTotalIncome();
        testUpdateTransaction();

        section("6. EXPENSE MANAGEMENT");
        testAddExpense();
        testViewExpenseTransactions();
        testFilterExpenseByCategory();
        testCalculateTotalExpenses();
        testNetBalance();

        section("7. INVOICE MANAGEMENT - CREATION");
        testCreateInvoiceWithMultipleItems();
        testInvoiceCalculations();
        testViewAllInvoices();
        testSearchInvoiceById();
        testSearchInvoiceByNumber();
        testViewInvoicesByCustomer();

        section("8. PAYMENT MANAGEMENT");
        testPartialPayment();
        testInvoiceStatusAfterPartialPayment();
        testFullPayment();
        testInvoiceStatusAfterFullPayment();
        testPaymentHistory();
        testViewAllPayments();

        section("9. FINANCIAL REPORTS");
        testPersonalFinanceSummary();
        testMonthlyReport();
        testYearlyReport();
        testCategoryWiseExpenseReport();
        testInvoiceRevenueSummary();

        section("10. INVALID INPUT & EDGE CASE TESTS");
        testInvalidEmail();
        testInvalidPhone();
        testNegativeAmount();
        testZeroAmount();
        testPaymentExceedingBalance();
        testPaymentOnCancelledInvoice();
        testDeleteCustomerWithInvoicesPrevented();
        testDeleteUsedCategoryPrevented();
        testCategoryTypeMismatch();

        section("11. DATABASE PERSISTENCE TEST");
        testDataPersistence();

        section("12. INVOICE CANCEL TEST");
        testCancelInvoice();

        section("13. DELETE OPERATIONS");
        testDeleteTransaction();
        testDeleteCustomer();

        // ── Final Report ──────────────────────────────────────────────────────
        printFinalReport();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SECTION 1: DATABASE
    // ══════════════════════════════════════════════════════════════════════════

    private static void testDatabaseConnection() {
        try {
            boolean connected = DBConnection.testConnection();
            assertTrue("DB-01: JDBC connection to billbuddy_db on 127.0.0.1:3306", connected);
        } catch (Exception e) {
            fail("DB-01: JDBC connection", e.getMessage());
        }
    }

    private static void testAllTablesExist() {
        String[] tables = {"customers", "categories", "transactions", "invoices", "invoice_items", "payments"};
        try (Connection conn = DBConnection.getConnection()) {
            DatabaseMetaData meta = conn.getMetaData();
            for (String table : tables) {
                ResultSet rs = meta.getTables(null, null, table, new String[]{"TABLE"});
                boolean exists = rs.next();
                assertTrue("DB-02: Table '" + table + "' exists", exists);
                rs.close();
            }
        } catch (SQLException e) {
            fail("DB-02: Table existence check", e.getMessage());
        }
    }

    private static void testDefaultCategoriesExist() {
        try {
            List<Category> incCats = categoryService.getCategoriesByType("INCOME");
            List<Category> expCats = categoryService.getCategoriesByType("EXPENSE");
            assertTrue("DB-03: Default INCOME categories seeded (expected >=9, got " + incCats.size() + ")",
                    incCats.size() >= 9);
            assertTrue("DB-04: Default EXPENSE categories seeded (expected >=12, got " + expCats.size() + ")",
                    expCats.size() >= 12);

            // Check specific categories
            boolean hasFood = expCats.stream().anyMatch(c -> c.getCategoryName().equalsIgnoreCase("Food"));
            boolean hasSalary = incCats.stream().anyMatch(c -> c.getCategoryName().equalsIgnoreCase("Salary"));
            assertTrue("DB-05: 'Food' expense category exists", hasFood);
            assertTrue("DB-06: 'Salary' income category exists", hasSalary);

            // Store a valid income category ID for later tests
            testIncomeCatId = incCats.stream()
                    .filter(c -> c.getCategoryName().equalsIgnoreCase("Salary"))
                    .findFirst().get().getCategoryId();
        } catch (Exception e) {
            fail("DB-03/04: Default categories check", e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SECTION 2: INPUT VALIDATOR
    // ══════════════════════════════════════════════════════════════════════════

    private static void testInputValidation() {
        // Email validation
        assertTrue("VAL-01: Valid email accepted",        InputValidator.isValidEmail("test@example.com"));
        assertFalse("VAL-02: Invalid email rejected",     InputValidator.isValidEmail("notanemail"));
        assertFalse("VAL-03: Empty email rejected",       InputValidator.isValidEmail(""));
        assertFalse("VAL-04: Email without domain rejected", InputValidator.isValidEmail("test@"));

        // Phone validation
        assertTrue("VAL-05: Valid phone accepted",        InputValidator.isValidPhone("9876543210"));
        assertFalse("VAL-06: Short phone rejected",       InputValidator.isValidPhone("12345"));
        assertFalse("VAL-07: Phone starting with 1 rejected", InputValidator.isValidPhone("1234567890"));
        assertFalse("VAL-08: 11-digit phone rejected",    InputValidator.isValidPhone("98765432101"));

        // Amount validation
        assertTrue("VAL-09: Valid amount accepted",       InputValidator.isValidAmount(new BigDecimal("100.00")));
        assertFalse("VAL-10: Zero amount rejected",       InputValidator.isValidAmount(BigDecimal.ZERO));
        assertFalse("VAL-11: Negative amount rejected",   InputValidator.isValidAmount(new BigDecimal("-50")));
        assertFalse("VAL-12: Null amount rejected",       InputValidator.isValidAmount(null));

        // Date validation
        assertTrue("VAL-13: Valid date accepted",         InputValidator.isValidDate("2024-11-26"));
        assertFalse("VAL-14: Invalid date format rejected", InputValidator.isValidDate("26-11-2024"));
        assertFalse("VAL-15: Empty date rejected",        InputValidator.isValidDate(""));

        // Payment method
        assertTrue("VAL-16: CASH accepted",               InputValidator.isValidPaymentMethod("CASH"));
        assertTrue("VAL-17: UPI accepted",                InputValidator.isValidPaymentMethod("UPI"));
        assertTrue("VAL-18: CARD accepted",               InputValidator.isValidPaymentMethod("CARD"));
        assertTrue("VAL-19: BANK_TRANSFER accepted",      InputValidator.isValidPaymentMethod("BANK_TRANSFER"));
        assertFalse("VAL-20: Invalid method rejected",    InputValidator.isValidPaymentMethod("PAYPAL"));

        // Category type
        assertTrue("VAL-21: INCOME type accepted",        InputValidator.isValidCategoryType("INCOME"));
        assertTrue("VAL-22: EXPENSE type accepted",       InputValidator.isValidCategoryType("EXPENSE"));
        assertFalse("VAL-23: Invalid type rejected",      InputValidator.isValidCategoryType("REVENUE"));

        // Safe parse
        assertEquals("VAL-24: parseIntSafe valid",        42, InputValidator.parseIntSafe("42"));
        assertEquals("VAL-25: parseIntSafe invalid",      -1, InputValidator.parseIntSafe("abc"));
        assertNotNull("VAL-26: parseBigDecimalSafe valid", InputValidator.parseBigDecimalSafe("99.99"));
        assertNull("VAL-27: parseBigDecimalSafe invalid",  InputValidator.parseBigDecimalSafe("abc"));
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SECTION 3: CUSTOMER MANAGEMENT
    // ══════════════════════════════════════════════════════════════════════════

    private static void testAddCustomer() {
        try {
            // Use unique email with timestamp to avoid conflicts on re-runs
            String uniqueEmail = "testuser_" + System.currentTimeMillis() + "@billbuddy.test";
            testCustomerId = customerService.addCustomer(
                    "Test Customer BillBuddy",
                    uniqueEmail,
                    "9988776655",
                    "123 Test Street, Test City"
            );
            assertTrue("CUST-01: Add customer returns positive ID (got " + testCustomerId + ")",
                    testCustomerId > 0);
        } catch (Exception e) {
            fail("CUST-01: Add customer", e.getMessage());
        }
    }

    private static void testViewAllCustomers() {
        try {
            List<Customer> customers = customerService.getAllCustomers();
            assertTrue("CUST-02: View all customers returns non-empty list (got " + customers.size() + ")",
                    !customers.isEmpty());
            // Verify our test customer is in the list
            boolean found = customers.stream().anyMatch(c -> c.getCustomerId() == testCustomerId);
            assertTrue("CUST-03: Newly added customer appears in list", found);
        } catch (Exception e) {
            fail("CUST-02/03: View all customers", e.getMessage());
        }
    }

    private static void testSearchCustomerById() {
        try {
            if (testCustomerId <= 0) { skip("CUST-04: Search by ID (no test customer)"); return; }
            Customer c = customerService.getCustomerById(testCustomerId);
            assertTrue("CUST-04: Search customer by ID - found", (c != null));
            assertEquals("CUST-05: Customer name matches", "Test Customer BillBuddy", c.getName());
            assertEquals("CUST-06: Customer phone matches", "9988776655", c.getPhone());
        } catch (Exception e) {
            fail("CUST-04: Search by ID", e.getMessage());
        }
    }

    private static void testSearchCustomerByName() {
        try {
            List<Customer> results = customerService.searchByName("BillBuddy");
            assertTrue("CUST-07: Search by name returns results (got " + results.size() + ")",
                    !results.isEmpty());
            boolean found = results.stream().anyMatch(c -> c.getCustomerId() == testCustomerId);
            assertTrue("CUST-08: Search by name finds the right customer", found);

            // Empty search should throw IllegalArgumentException
            boolean emptyRejected = false;
            try {
                customerService.searchByName("");
            } catch (IllegalArgumentException e) {
                emptyRejected = true;
            }
            assertTrue("CUST-08b: Empty search name rejected", emptyRejected);
        } catch (Exception e) {
            fail("CUST-07: Search by name", e.getMessage());
        }
    }

    private static void testUpdateCustomer() {
        try {
            if (testCustomerId <= 0) { skip("CUST-09: Update customer (no test customer)"); return; }
            String newEmail = "updated_" + System.currentTimeMillis() + "@billbuddy.test";
            boolean updated = customerService.updateCustomer(
                    testCustomerId,
                    "Test Customer Updated",
                    newEmail,
                    "9876543210",
                    "456 Updated Street, Updated City"
            );
            assertTrue("CUST-09: Update customer returns true", updated);

            // Verify update persisted
            Customer c = customerService.getCustomerById(testCustomerId);
            assertTrue("CUST-10: Updated customer found", (c != null));
            assertEquals("CUST-11: Updated name persisted", "Test Customer Updated", c.getName());
            assertEquals("CUST-12: Updated phone persisted", "9876543210", c.getPhone());
        } catch (Exception e) {
            fail("CUST-09: Update customer", e.getMessage());
        }
    }

    private static void testDuplicateEmailPrevented() {
        try {
            // Try to add a customer with an email that already belongs to our test customer
            Customer existing = customerService.getCustomerById(testCustomerId);
            if ((existing == null)) { skip("CUST-13: Duplicate email (no test customer)"); return; }
            String existingEmail = existing.getEmail();

            boolean exceptionThrown = false;
            try {
                customerService.addCustomer("Duplicate User", existingEmail, "9123456789", "Some Address");
            } catch (IllegalArgumentException e) {
                exceptionThrown = true;
            }
            assertTrue("CUST-13: Duplicate email correctly rejected", exceptionThrown);
        } catch (Exception e) {
            fail("CUST-13: Duplicate email test", e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SECTION 4: CATEGORY MANAGEMENT
    // ══════════════════════════════════════════════════════════════════════════

    private static void testAddCategory() {
        try {
            testCategoryId = categoryService.addCategory("Test Transport Fuel " + System.currentTimeMillis(), "EXPENSE");
            assertTrue("CAT-01: Add expense category returns positive ID (got " + testCategoryId + ")",
                    testCategoryId > 0);

            int incCatId = categoryService.addCategory("Test Consulting " + System.currentTimeMillis(), "INCOME");
            assertTrue("CAT-02: Add income category returns positive ID", incCatId > 0);
        } catch (Exception e) {
            fail("CAT-01: Add category", e.getMessage());
        }
    }

    private static void testViewAllCategories() {
        try {
            List<Category> all  = categoryService.getAllCategories();
            List<Category> inc  = categoryService.getCategoriesByType("INCOME");
            List<Category> exp  = categoryService.getCategoriesByType("EXPENSE");
            assertTrue("CAT-03: View all categories not empty (got " + all.size() + ")", !all.isEmpty());
            assertTrue("CAT-04: Income categories not empty (got " + inc.size() + ")", !inc.isEmpty());
            assertTrue("CAT-05: Expense categories not empty (got " + exp.size() + ")", !exp.isEmpty());

            // Ensure types are correct
            for (Category c : inc)  assertEquals("CAT-06: All income cats have type INCOME", "INCOME", c.getCategoryType());
            for (Category c : exp)  assertEquals("CAT-07: All expense cats have type EXPENSE", "EXPENSE", c.getCategoryType());
        } catch (Exception e) {
            fail("CAT-03: View categories", e.getMessage());
        }
    }

    private static void testUpdateCategory() {
        try {
            if (testCategoryId <= 0) { skip("CAT-08: Update category"); return; }
            String newName = "Updated Fuel Test " + System.currentTimeMillis();
            boolean updated = categoryService.updateCategory(testCategoryId, newName, "EXPENSE");
            assertTrue("CAT-08: Update category returns true", updated);
            Category cat = categoryService.getCategoryById(testCategoryId);
            assertTrue("CAT-09: Updated category found", (cat != null));
            assertEquals("CAT-10: Updated category name persisted", newName, cat.getCategoryName());
        } catch (Exception e) {
            fail("CAT-08: Update category", e.getMessage());
        }
    }

    private static void testDeleteUnusedCategory() {
        try {
            // Add a brand new category and immediately delete it (unused)
            int tempId = categoryService.addCategory("TempDeleteTest_" + System.currentTimeMillis(), "EXPENSE");
            assertTrue("CAT-11: Temp category added for delete test", tempId > 0);
            boolean deleted = categoryService.deleteCategory(tempId);
            assertTrue("CAT-12: Unused category deleted successfully", deleted);
            Category check = categoryService.getCategoryById(tempId);
            assertFalse("CAT-13: Deleted category no longer found", (check != null));
        } catch (Exception e) {
            fail("CAT-11: Delete unused category", e.getMessage());
        }
    }

    private static void testDuplicateCategoryPrevented() {
        try {
            boolean thrown = false;
            try {
                // Try adding "Food" EXPENSE twice
                categoryService.addCategory("Food", "EXPENSE");
            } catch (IllegalArgumentException e) {
                thrown = true;
            }
            assertTrue("CAT-14: Duplicate category name+type rejected", thrown);
        } catch (Exception e) {
            fail("CAT-14: Duplicate category test", e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SECTION 5: INCOME MANAGEMENT
    // ══════════════════════════════════════════════════════════════════════════

    private static void testAddIncome() {
        try {
            if (testIncomeCatId <= 0) { fail("INC-01: Add income (no salary category ID)"); return; }
            testTransactionId = transactionService.addTransaction(
                    testIncomeCatId,
                    "INCOME",
                    new BigDecimal("55000.00"),
                    "November 2024 salary",
                    "2024-11-01"
            );
            assertTrue("INC-01: Add income returns positive ID (got " + testTransactionId + ")",
                    testTransactionId > 0);
        } catch (Exception e) {
            fail("INC-01: Add income", e.getMessage());
        }
    }

    private static void testViewIncomeTransactions() {
        try {
            List<Transaction> incomes = transactionService.getIncomeTransactions();
            assertTrue("INC-02: View income transactions not empty (got " + incomes.size() + ")",
                    !incomes.isEmpty());
            // Verify types
            for (Transaction t : incomes) {
                assertEquals("INC-03: All income transactions have type INCOME", "INCOME", t.getTransactionType());
            }
            // Check our test transaction is there
            boolean found = incomes.stream().anyMatch(t -> t.getTransactionId() == testTransactionId);
            assertTrue("INC-04: Newly added income appears in list", found);
        } catch (Exception e) {
            fail("INC-02: View income transactions", e.getMessage());
        }
    }

    private static void testFilterIncomeByCategory() {
        try {
            List<Transaction> byCategory = transactionService.getTransactionsByCategory("INCOME", testIncomeCatId);
            assertTrue("INC-05: Filter income by category returns results (got " + byCategory.size() + ")",
                    !byCategory.isEmpty());
            for (Transaction t : byCategory) {
                assertEquals("INC-06: Filtered income all have correct category ID", testIncomeCatId, t.getCategoryId());
            }
        } catch (Exception e) {
            fail("INC-05: Filter income by category", e.getMessage());
        }
    }

    private static void testFilterIncomeByDateRange() {
        try {
            String from = "2024-11-01";
            String to   = "2024-11-30";
            List<Transaction> byDate = transactionService.getTransactionsByDateRange("INCOME", from, to);
            assertTrue("INC-07: Filter income by date range returns results (got " + byDate.size() + ")",
                    !byDate.isEmpty());
            for (Transaction t : byDate) {
                boolean inRange = t.getTransactionDate().compareTo(from) >= 0 && t.getTransactionDate().compareTo(to) <= 0;
                assertTrue("INC-08: All filtered transactions within date range", inRange);
            }
        } catch (Exception e) {
            fail("INC-07: Filter income by date", e.getMessage());
        }
    }

    private static void testCalculateTotalIncome() {
        try {
            BigDecimal total = transactionService.getTotalIncome();
            assertTrue("INC-09: Total income > 0 (got " + total + ")", total.compareTo(BigDecimal.ZERO) > 0);
        } catch (Exception e) {
            fail("INC-09: Calculate total income", e.getMessage());
        }
    }

    private static void testUpdateTransaction() {
        try {
            if (testTransactionId <= 0) { skip("INC-10: Update transaction"); return; }
            boolean updated = transactionService.updateTransaction(
                    testTransactionId,
                    testIncomeCatId,
                    new BigDecimal("60000.00"),
                    "Updated salary - November 2024",
                    "2024-11-01"
            );
            assertTrue("INC-10: Update transaction returns true", updated);
            Transaction t = transactionService.getTransactionById(testTransactionId);
            assertTrue("INC-11: Updated transaction found", (t != null));
            assertEquals("INC-12: Updated amount persisted",
                    0, new BigDecimal("60000.00").compareTo(t.getAmount()));
        } catch (Exception e) {
            fail("INC-10: Update transaction", e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SECTION 6: EXPENSE MANAGEMENT
    // ══════════════════════════════════════════════════════════════════════════

    private static void testAddExpense() {
        try {
            // Get Food category ID
            List<Category> expCats = categoryService.getCategoriesByType("EXPENSE");
            int foodCatId = expCats.stream()
                    .filter(c -> c.getCategoryName().equalsIgnoreCase("Food"))
                    .findFirst().get().getCategoryId();

            int expId = transactionService.addTransaction(
                    foodCatId,
                    "EXPENSE",
                    new BigDecimal("3500.00"),
                    "November grocery shopping",
                    "2024-11-05"
            );
            assertTrue("EXP-01: Add expense returns positive ID (got " + expId + ")", expId > 0);

            // Add a second expense (Bills)
            int billsCatId = expCats.stream()
                    .filter(c -> c.getCategoryName().equalsIgnoreCase("Bills"))
                    .findFirst().get().getCategoryId();
            int expId2 = transactionService.addTransaction(
                    billsCatId, "EXPENSE", new BigDecimal("2200.00"),
                    "Electricity bill", "2024-11-10");
            assertTrue("EXP-02: Add second expense (bills) returns positive ID", expId2 > 0);
        } catch (Exception e) {
            fail("EXP-01: Add expense", e.getMessage());
        }
    }

    private static void testViewExpenseTransactions() {
        try {
            List<Transaction> expenses = transactionService.getExpenseTransactions();
            assertTrue("EXP-03: View expense transactions not empty (got " + expenses.size() + ")",
                    !expenses.isEmpty());
            for (Transaction t : expenses) {
                assertEquals("EXP-04: All expense transactions have type EXPENSE", "EXPENSE", t.getTransactionType());
            }
        } catch (Exception e) {
            fail("EXP-03: View expense transactions", e.getMessage());
        }
    }

    private static void testFilterExpenseByCategory() {
        try {
            List<Category> expCats = categoryService.getCategoriesByType("EXPENSE");
            int foodCatId = expCats.stream()
                    .filter(c -> c.getCategoryName().equalsIgnoreCase("Food"))
                    .findFirst().get().getCategoryId();
            List<Transaction> byCategory = transactionService.getTransactionsByCategory("EXPENSE", foodCatId);
            assertTrue("EXP-05: Filter expense by Food category returns results (got " + byCategory.size() + ")",
                    !byCategory.isEmpty());
        } catch (Exception e) {
            fail("EXP-05: Filter expense by category", e.getMessage());
        }
    }

    private static void testCalculateTotalExpenses() {
        try {
            BigDecimal total = transactionService.getTotalExpenses();
            assertTrue("EXP-06: Total expenses > 0 (got " + total + ")", total.compareTo(BigDecimal.ZERO) > 0);
        } catch (Exception e) {
            fail("EXP-06: Calculate total expenses", e.getMessage());
        }
    }

    private static void testNetBalance() {
        try {
            BigDecimal income   = transactionService.getTotalIncome();
            BigDecimal expenses = transactionService.getTotalExpenses();
            BigDecimal net      = transactionService.getNetBalance();
            BigDecimal expected = income.subtract(expenses);
            assertEquals("EXP-07: Net balance = income - expenses", 0, expected.compareTo(net));
            System.out.printf("         Income=%.2f | Expenses=%.2f | Net=%.2f%n",
                    income.doubleValue(), expenses.doubleValue(), net.doubleValue());
        } catch (Exception e) {
            fail("EXP-07: Net balance calculation", e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SECTION 7: INVOICE MANAGEMENT
    // ══════════════════════════════════════════════════════════════════════════

    private static void testCreateInvoiceWithMultipleItems() {
        try {
            if (testCustomerId <= 0) { fail("INV-01: Create invoice (no test customer)"); return; }

            List<InvoiceItem> items = new ArrayList<>();
            items.add(new InvoiceItem(0, "Website Development",  1,  new BigDecimal("25000.00")));
            items.add(new InvoiceItem(0, "Mobile App Design",    2,  new BigDecimal("8000.00")));
            items.add(new InvoiceItem(0, "Domain Registration",  1,  new BigDecimal("1500.00")));
            items.add(new InvoiceItem(0, "Annual Hosting Plan",  12, new BigDecimal("150.00")));

            testInvoiceId = invoiceService.createInvoice(
                    testCustomerId,
                    items,
                    new BigDecimal("1000.00"),   // discount
                    new BigDecimal("7452.00"),   // GST
                    "2024-11-20",
                    "2024-12-20"
            );
            assertTrue("INV-01: Create invoice with 4 items returns positive ID (got " + testInvoiceId + ")",
                    testInvoiceId > 0);
        } catch (Exception e) {
            fail("INV-01: Create invoice with multiple items", e.getMessage());
        }
    }

    private static void testInvoiceCalculations() {
        try {
            if (testInvoiceId <= 0) { skip("INV-02: Invoice calculations (no test invoice)"); return; }
            Invoice inv = invoiceService.getInvoiceById(testInvoiceId);
            assertTrue("INV-02: Invoice found by ID", (inv != null));

            Invoice invoice = inv;
            testInvoiceNumber = invoice.getInvoiceNumber();

            // Expected:
            // Website Dev: 1 × 25000 = 25000
            // Mobile App:  2 × 8000  = 16000
            // Domain:      1 × 1500  = 1500
            // Hosting:     12 × 150  = 1800
            // Subtotal = 44300
            // Total = 44300 - 1000 + 7452 = 50752
            BigDecimal expectedSubtotal = new BigDecimal("44300.00");
            BigDecimal expectedTotal    = new BigDecimal("50752.00");

            assertEquals("INV-03: Invoice subtotal correct (expected 44300.00)",
                    0, expectedSubtotal.compareTo(invoice.getSubtotal()));
            assertEquals("INV-04: Invoice total correct (subtotal-discount+gst = 50752.00)",
                    0, expectedTotal.compareTo(invoice.getTotalAmount()));
            assertEquals("INV-05: Invoice initial status is UNPAID",
                    "UNPAID", invoice.getStatus());
            assertEquals("INV-06: Invoice initial amount_paid is 0",
                    0, BigDecimal.ZERO.compareTo(invoice.getAmountPaid()));
            assertEquals("INV-07: Invoice has 4 items",
                    4, invoice.getItems().size());

            // Check discount and GST stored
            assertEquals("INV-08: Discount stored correctly",
                    0, new BigDecimal("1000.00").compareTo(invoice.getDiscount()));
            assertEquals("INV-09: GST stored correctly",
                    0, new BigDecimal("7452.00").compareTo(invoice.getGstAmount()));

            // Outstanding balance
            BigDecimal outstanding = invoice.getOutstandingBalance();
            assertEquals("INV-10: Outstanding balance = total (before any payment)",
                    0, expectedTotal.compareTo(outstanding));

            // Invoice number format
            assertTrue("INV-11: Invoice number has correct format (INV-NNNN)",
                    testInvoiceNumber.matches("INV-\\d{4}"));

            System.out.printf("         Invoice#=%s | Subtotal=%.2f | Total=%.2f%n",
                    testInvoiceNumber, invoice.getSubtotal().doubleValue(), invoice.getTotalAmount().doubleValue());

            // Check individual item subtotals
            Map<String, BigDecimal> expected = new HashMap<>();
            expected.put("Website Development", new BigDecimal("25000.00"));
            expected.put("Mobile App Design",   new BigDecimal("16000.00"));
            expected.put("Domain Registration", new BigDecimal("1500.00"));
            expected.put("Annual Hosting Plan", new BigDecimal("1800.00"));

            for (InvoiceItem item : invoice.getItems()) {
                BigDecimal exp = expected.get(item.getItemName());
                if (exp != null) {
                    assertEquals("INV-12: Item subtotal correct for " + item.getItemName(),
                            0, exp.compareTo(item.getSubtotal()));
                }
            }
        } catch (Exception e) {
            fail("INV-02: Invoice calculations", e.getMessage());
        }
    }

    private static void testViewAllInvoices() {
        try {
            List<Invoice> invoices = invoiceService.getAllInvoices();
            assertTrue("INV-13: View all invoices returns non-empty list (got " + invoices.size() + ")",
                    !invoices.isEmpty());
            boolean found = invoices.stream().anyMatch(i -> i.getInvoiceId() == testInvoiceId);
            assertTrue("INV-14: Test invoice appears in all invoices list", found);
        } catch (Exception e) {
            fail("INV-13: View all invoices", e.getMessage());
        }
    }

    private static void testSearchInvoiceById() {
        try {
            if (testInvoiceId <= 0) { skip("INV-15: Search invoice by ID"); return; }
            Invoice inv = invoiceService.getInvoiceById(testInvoiceId);
            assertTrue("INV-15: Search invoice by ID finds invoice", (inv != null));
        } catch (Exception e) {
            fail("INV-15: Search invoice by ID", e.getMessage());
        }
    }

    private static void testSearchInvoiceByNumber() {
        try {
            if (testInvoiceNumber.isEmpty()) { skip("INV-16: Search by number"); return; }
            Invoice inv = invoiceService.getInvoiceByNumber(testInvoiceNumber);
            assertTrue("INV-16: Search invoice by number finds invoice (" + testInvoiceNumber + ")", (inv != null));
            assertEquals("INV-17: Invoice found by number has correct ID",
                    testInvoiceId, inv.getInvoiceId());
        } catch (Exception e) {
            fail("INV-16: Search invoice by number", e.getMessage());
        }
    }

    private static void testViewInvoicesByCustomer() {
        try {
            if (testCustomerId <= 0) { skip("INV-18: Invoices by customer"); return; }
            List<Invoice> invoices = invoiceService.getInvoicesByCustomer(testCustomerId);
            assertTrue("INV-18: Invoices by customer not empty (got " + invoices.size() + ")",
                    !invoices.isEmpty());
            boolean found = invoices.stream().anyMatch(i -> i.getInvoiceId() == testInvoiceId);
            assertTrue("INV-19: Test invoice found in customer's invoice list", found);
        } catch (Exception e) {
            fail("INV-18: Invoices by customer", e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SECTION 8: PAYMENT MANAGEMENT
    // ══════════════════════════════════════════════════════════════════════════

    private static void testPartialPayment() {
        try {
            if (testInvoiceId <= 0) { fail("PAY-01: Partial payment (no invoice)"); return; }
            // Invoice total = 50752.00, pay 20000 first (partial)
            testPaymentId = paymentService.recordPayment(
                    testInvoiceId,
                    new BigDecimal("20000.00"),
                    "UPI",
                    "2024-11-25"
            );
            assertTrue("PAY-01: Partial payment recorded, positive ID returned (got " + testPaymentId + ")",
                    testPaymentId > 0);
        } catch (Exception e) {
            fail("PAY-01: Partial payment", e.getMessage());
        }
    }

    private static void testInvoiceStatusAfterPartialPayment() {
        try {
            if (testInvoiceId <= 0) { skip("PAY-02: Status after partial payment"); return; }
            Invoice inv = invoiceService.getInvoiceById(testInvoiceId);
            assertTrue("PAY-02: Invoice found after partial payment", (inv != null));
            Invoice invoice = inv;
            assertEquals("PAY-03: Invoice status is PARTIALLY_PAID after partial payment",
                    "PARTIALLY_PAID", invoice.getStatus());
            assertEquals("PAY-04: Amount paid is 20000.00",
                    0, new BigDecimal("20000.00").compareTo(invoice.getAmountPaid()));
            BigDecimal expectedBalance = new BigDecimal("30752.00"); // 50752 - 20000
            assertEquals("PAY-05: Outstanding balance is 30752.00",
                    0, expectedBalance.compareTo(invoice.getOutstandingBalance()));
            System.out.printf("         Paid=20000.00 | Outstanding=%.2f | Status=%s%n",
                    invoice.getOutstandingBalance().doubleValue(), invoice.getStatus());
        } catch (Exception e) {
            fail("PAY-02: Status after partial payment", e.getMessage());
        }
    }

    private static void testFullPayment() {
        try {
            if (testInvoiceId <= 0) { fail("PAY-06: Full payment (no invoice)"); return; }
            // Pay remaining 30752.00
            int payId2 = paymentService.recordPayment(
                    testInvoiceId,
                    new BigDecimal("30752.00"),
                    "BANK_TRANSFER",
                    "2024-11-30"
            );
            assertTrue("PAY-06: Full (remaining) payment recorded, positive ID (got " + payId2 + ")",
                    payId2 > 0);
        } catch (Exception e) {
            fail("PAY-06: Full payment", e.getMessage());
        }
    }

    private static void testInvoiceStatusAfterFullPayment() {
        try {
            if (testInvoiceId <= 0) { skip("PAY-07: Status after full payment"); return; }
            Invoice inv = invoiceService.getInvoiceById(testInvoiceId);
            assertTrue("PAY-07: Invoice found after full payment", (inv != null));
            Invoice invoice = inv;
            assertEquals("PAY-08: Invoice status is PAID after full payment",
                    "PAID", invoice.getStatus());
            assertEquals("PAY-09: Amount paid equals total (50752.00)",
                    0, new BigDecimal("50752.00").compareTo(invoice.getAmountPaid()));
            assertEquals("PAY-10: Outstanding balance is ZERO",
                    0, BigDecimal.ZERO.compareTo(invoice.getOutstandingBalance()));
            System.out.printf("         Total=%.2f | Paid=%.2f | Balance=%.2f | Status=%s%n",
                    invoice.getTotalAmount().doubleValue(), invoice.getAmountPaid().doubleValue(),
                    invoice.getOutstandingBalance().doubleValue(), invoice.getStatus());
        } catch (Exception e) {
            fail("PAY-07: Status after full payment", e.getMessage());
        }
    }

    private static void testPaymentHistory() {
        try {
            if (testInvoiceId <= 0) { skip("PAY-11: Payment history"); return; }
            List<Payment> payments = paymentService.getPaymentsForInvoice(testInvoiceId);
            assertEquals("PAY-11: Invoice has exactly 2 payments recorded", 2, payments.size());

            // Verify payment methods
            boolean hasUPI = payments.stream().anyMatch(p -> "UPI".equals(p.getPaymentMethod()));
            boolean hasBank = payments.stream().anyMatch(p -> "BANK_TRANSFER".equals(p.getPaymentMethod()));
            assertTrue("PAY-12: UPI payment found in history", hasUPI);
            assertTrue("PAY-13: BANK_TRANSFER payment found in history", hasBank);

            // Total of payments
            BigDecimal totalPaid = payments.stream()
                    .map(Payment::getAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            assertEquals("PAY-14: Sum of payments equals 50752.00",
                    0, new BigDecimal("50752.00").compareTo(totalPaid));
        } catch (Exception e) {
            fail("PAY-11: Payment history", e.getMessage());
        }
    }

    private static void testViewAllPayments() {
        try {
            List<Payment> all = paymentService.getAllPayments();
            assertTrue("PAY-15: View all payments returns non-empty list (got " + all.size() + ")", !all.isEmpty());
        } catch (Exception e) {
            fail("PAY-15: View all payments", e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SECTION 9: FINANCIAL REPORTS
    // ══════════════════════════════════════════════════════════════════════════

    private static void testPersonalFinanceSummary() {
        try {
            BigDecimal income   = reportService.getTotalIncome();
            BigDecimal expenses = reportService.getTotalExpenses();
            BigDecimal net      = reportService.getNetBalance();
            assertTrue("RPT-01: Total income > 0 (got " + income + ")", income.compareTo(BigDecimal.ZERO) > 0);
            assertTrue("RPT-02: Total expenses > 0 (got " + expenses + ")", expenses.compareTo(BigDecimal.ZERO) > 0);
            BigDecimal expectedNet = income.subtract(expenses);
            assertEquals("RPT-03: Net balance = income - expenses", 0, expectedNet.compareTo(net));
            System.out.printf("         Income=%.2f | Expenses=%.2f | Net=%.2f%n",
                    income.doubleValue(), expenses.doubleValue(), net.doubleValue());
        } catch (Exception e) {
            fail("RPT-01: Personal finance summary", e.getMessage());
        }
    }

    private static void testMonthlyReport() {
        try {
            BigDecimal novIncome   = reportService.getMonthlyIncome(2024, 11);
            BigDecimal novExpenses = reportService.getMonthlyExpenses(2024, 11);
            assertTrue("RPT-04: Monthly income for Nov 2024 > 0 (got " + novIncome + ")",
                    novIncome.compareTo(BigDecimal.ZERO) > 0);
            assertTrue("RPT-05: Monthly expenses for Nov 2024 > 0 (got " + novExpenses + ")",
                    novExpenses.compareTo(BigDecimal.ZERO) > 0);
            System.out.printf("         Nov2024 Income=%.2f | Expenses=%.2f%n",
                    novIncome.doubleValue(), novExpenses.doubleValue());
        } catch (Exception e) {
            fail("RPT-04: Monthly report", e.getMessage());
        }
    }

    private static void testYearlyReport() {
        try {
            BigDecimal year2024Inc = reportService.getYearlyIncome(2024);
            BigDecimal year2024Exp = reportService.getYearlyExpenses(2024);
            assertTrue("RPT-06: Yearly income for 2024 > 0 (got " + year2024Inc + ")",
                    year2024Inc.compareTo(BigDecimal.ZERO) > 0);
            assertTrue("RPT-07: Yearly expenses for 2024 > 0 (got " + year2024Exp + ")",
                    year2024Exp.compareTo(BigDecimal.ZERO) > 0);
            System.out.printf("         Year2024 Income=%.2f | Expenses=%.2f%n",
                    year2024Inc.doubleValue(), year2024Exp.doubleValue());
        } catch (Exception e) {
            fail("RPT-06: Yearly report", e.getMessage());
        }
    }

    private static void testCategoryWiseExpenseReport() {
        try {
            List<Object[]> results = reportService.getCategoryWiseExpenses();
            assertTrue("RPT-08: Category-wise expense report not empty (got " + results.size() + " categories)",
                    !results.isEmpty());
            // Ensure Food is in there
            boolean hasFood = results.stream().anyMatch(r -> "Food".equalsIgnoreCase((String)r[0]));
            assertTrue("RPT-09: Food appears in category-wise report", hasFood);
            // Print top categories
            System.out.println("         Top expense categories:");
            results.stream().limit(3).forEach(r ->
                    System.out.printf("           %s = %.2f%n", r[0], ((BigDecimal)r[1]).doubleValue()));
        } catch (Exception e) {
            fail("RPT-08: Category-wise expense report", e.getMessage());
        }
    }

    private static void testInvoiceRevenueSummary() {
        try {
            BigDecimal totalValue    = reportService.getTotalInvoiceValue();
            BigDecimal totalReceived = reportService.getTotalInvoicePaymentsReceived();
            BigDecimal outstanding   = reportService.getTotalOutstandingBalance();
            assertTrue("RPT-10: Total invoice value > 0 (got " + totalValue + ")",
                    totalValue.compareTo(BigDecimal.ZERO) > 0);
            assertTrue("RPT-11: Total invoice payments received > 0 (got " + totalReceived + ")",
                    totalReceived.compareTo(BigDecimal.ZERO) > 0);
            assertTrue("RPT-12: Outstanding balance >= 0 (got " + outstanding + ")",
                    outstanding.compareTo(BigDecimal.ZERO) >= 0);
            System.out.printf("         InvoiceValue=%.2f | Received=%.2f | Outstanding=%.2f%n",
                    totalValue.doubleValue(), totalReceived.doubleValue(), outstanding.doubleValue());
        } catch (Exception e) {
            fail("RPT-10: Invoice revenue summary", e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SECTION 10: INVALID INPUT & EDGE CASES
    // ══════════════════════════════════════════════════════════════════════════

    private static void testInvalidEmail() {
        try {
            boolean thrown = false;
            try {
                customerService.addCustomer("Bad Email User", "notvalid@@email", "9876543210", "Some Address");
            } catch (IllegalArgumentException e) { thrown = true; }
            assertTrue("EDGE-01: Invalid email format rejected", thrown);
        } catch (Exception e) { fail("EDGE-01", e.getMessage()); }
    }

    private static void testInvalidPhone() {
        try {
            boolean thrown = false;
            try {
                customerService.addCustomer("Bad Phone User", "good" + System.currentTimeMillis() + "@test.com",
                        "12345", "Some Address");
            } catch (IllegalArgumentException e) { thrown = true; }
            assertTrue("EDGE-02: Invalid phone number rejected (too short)", thrown);
        } catch (Exception e) { fail("EDGE-02", e.getMessage()); }
    }

    private static void testNegativeAmount() {
        try {
            if (testIncomeCatId <= 0) { skip("EDGE-03: Negative amount"); return; }
            boolean thrown = false;
            try {
                transactionService.addTransaction(testIncomeCatId, "INCOME",
                        new BigDecimal("-500.00"), "Negative test", "2024-11-26");
            } catch (IllegalArgumentException e) { thrown = true; }
            assertTrue("EDGE-03: Negative transaction amount rejected", thrown);
        } catch (Exception e) { fail("EDGE-03", e.getMessage()); }
    }

    private static void testZeroAmount() {
        try {
            if (testIncomeCatId <= 0) { skip("EDGE-04: Zero amount"); return; }
            boolean thrown = false;
            try {
                transactionService.addTransaction(testIncomeCatId, "INCOME",
                        BigDecimal.ZERO, "Zero amount test", "2024-11-26");
            } catch (IllegalArgumentException e) { thrown = true; }
            assertTrue("EDGE-04: Zero transaction amount rejected", thrown);
        } catch (Exception e) { fail("EDGE-04", e.getMessage()); }
    }

    private static void testPaymentExceedingBalance() {
        try {
            // Create a fresh invoice with known total
            if (testCustomerId <= 0) { skip("EDGE-05: Overpayment test (no customer)"); return; }
            List<InvoiceItem> items = new ArrayList<>();
            items.add(new InvoiceItem(0, "Single Item", 1, new BigDecimal("1000.00")));
            int tempInvId = invoiceService.createInvoice(
                    testCustomerId, items, BigDecimal.ZERO, BigDecimal.ZERO,
                    "2024-11-26", "2024-12-26");

            boolean thrown = false;
            try {
                paymentService.recordPayment(tempInvId, new BigDecimal("5000.00"), "CASH", "2024-11-26");
            } catch (IllegalArgumentException e) { thrown = true; }
            assertTrue("EDGE-05: Payment exceeding invoice balance rejected", thrown);

            // Cancel this temp invoice
            invoiceService.cancelInvoice(tempInvId);
        } catch (Exception e) { fail("EDGE-05", e.getMessage()); }
    }

    private static void testPaymentOnCancelledInvoice() {
        try {
            if (testCustomerId <= 0) { skip("EDGE-06: Payment on cancelled invoice"); return; }
            List<InvoiceItem> items = new ArrayList<>();
            items.add(new InvoiceItem(0, "Cancel Test Item", 1, new BigDecimal("500.00")));
            int cancelInvId = invoiceService.createInvoice(
                    testCustomerId, items, BigDecimal.ZERO, BigDecimal.ZERO,
                    "2024-11-26", "2024-12-26");
            invoiceService.cancelInvoice(cancelInvId);

            boolean thrown = false;
            try {
                paymentService.recordPayment(cancelInvId, new BigDecimal("100.00"), "CASH", "2024-11-26");
            } catch (IllegalStateException e) { thrown = true; }
            assertTrue("EDGE-06: Payment on CANCELLED invoice rejected", thrown);
        } catch (Exception e) { fail("EDGE-06", e.getMessage()); }
    }

    private static void testDeleteCustomerWithInvoicesPrevented() {
        try {
            if (testCustomerId <= 0) { skip("EDGE-07: Delete customer with invoices"); return; }
            boolean thrown = false;
            try {
                customerService.deleteCustomer(testCustomerId);
            } catch (IllegalStateException e) { thrown = true; }
            assertTrue("EDGE-07: Deleting customer with invoices correctly rejected", thrown);
        } catch (Exception e) { fail("EDGE-07", e.getMessage()); }
    }

    private static void testDeleteUsedCategoryPrevented() {
        try {
            // Try to delete the salary category which has transactions
            List<Category> incCats = categoryService.getCategoriesByType("INCOME");
            int salaryCatId = incCats.stream()
                    .filter(c -> c.getCategoryName().equalsIgnoreCase("Salary"))
                    .findFirst().get().getCategoryId();
            boolean thrown = false;
            try {
                categoryService.deleteCategory(salaryCatId);
            } catch (IllegalStateException e) { thrown = true; }
            assertTrue("EDGE-08: Deleting category used by transactions correctly rejected", thrown);
        } catch (Exception e) { fail("EDGE-08", e.getMessage()); }
    }

    private static void testCategoryTypeMismatch() {
        try {
            if (testIncomeCatId <= 0) { skip("EDGE-09: Category type mismatch"); return; }
            // Try to add an EXPENSE transaction with an INCOME category
            boolean thrown = false;
            try {
                transactionService.addTransaction(testIncomeCatId, "EXPENSE",
                        new BigDecimal("100.00"), "Type mismatch test", "2024-11-26");
            } catch (IllegalArgumentException e) { thrown = true; }
            assertTrue("EDGE-09: EXPENSE transaction with INCOME category correctly rejected", thrown);
        } catch (Exception e) { fail("EDGE-09", e.getMessage()); }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SECTION 11: DATA PERSISTENCE
    // ══════════════════════════════════════════════════════════════════════════

    private static void testDataPersistence() {
        try {
            if (testCustomerId <= 0 || testInvoiceId <= 0) {
                skip("PERSIST-01: Data persistence (missing test data)");
                return;
            }
            // Re-query customer fresh from DB
            Customer c = customerService.getCustomerById(testCustomerId);
            assertTrue("PERSIST-01: Customer persists in DB after operations", (c != null));
            assertEquals("PERSIST-02: Customer name matches persisted value",
                    "Test Customer Updated", c.getName());

            // Re-query invoice
            Invoice inv = invoiceService.getInvoiceById(testInvoiceId);
            assertTrue("PERSIST-03: Invoice persists in DB", (inv != null));
            assertEquals("PERSIST-04: Invoice status persists as PAID", "PAID", inv.getStatus());
            assertEquals("PERSIST-05: Invoice amount_paid persists as 50752.00",
                    0, new BigDecimal("50752.00").compareTo(inv.getAmountPaid()));

            // Simulate "restart" by getting a new service instance
            CustomerService freshService = new CustomerService();
            Customer freshCustomer = freshService.getCustomerById(testCustomerId);
            assertTrue("PERSIST-06: Data accessible via new service instance (simulated restart)",
                    (freshCustomer != null));
        } catch (Exception e) {
            fail("PERSIST-01: Data persistence", e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SECTION 12: CANCEL INVOICE
    // ══════════════════════════════════════════════════════════════════════════

    private static void testCancelInvoice() {
        try {
            if (testCustomerId <= 0) { skip("CANCEL-01: Cancel invoice (no customer)"); return; }
            // Create a fresh UNPAID invoice to cancel
            List<InvoiceItem> items = new ArrayList<>();
            items.add(new InvoiceItem(0, "Cancellation Test Item", 3, new BigDecimal("500.00")));
            int cancelInvId = invoiceService.createInvoice(
                    testCustomerId, items, BigDecimal.ZERO, BigDecimal.ZERO,
                    "2024-11-26", "2024-12-11");

            boolean cancelled = invoiceService.cancelInvoice(cancelInvId);
            assertTrue("CANCEL-01: Invoice cancellation returns true", cancelled);

            Invoice inv = invoiceService.getInvoiceById(cancelInvId);
            assertTrue("CANCEL-02: Cancelled invoice found in DB", (inv != null));
            assertEquals("CANCEL-03: Invoice status is CANCELLED", "CANCELLED", inv.getStatus());

            // Try to cancel an already-cancelled invoice
            boolean thrown = false;
            try { invoiceService.cancelInvoice(cancelInvId); } catch (IllegalStateException e) { thrown = true; }
            assertTrue("CANCEL-04: Double-cancellation correctly rejected", thrown);
        } catch (Exception e) { fail("CANCEL-01", e.getMessage()); }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SECTION 13: DELETE OPERATIONS
    // ══════════════════════════════════════════════════════════════════════════

    private static void testDeleteTransaction() {
        try {
            if (testTransactionId <= 0) { skip("DEL-01: Delete transaction"); return; }
            boolean deleted = transactionService.deleteTransaction(testTransactionId);
            assertTrue("DEL-01: Delete transaction returns true", deleted);
            Transaction check = transactionService.getTransactionById(testTransactionId);
            assertFalse("DEL-02: Deleted transaction no longer found", (check != null));
        } catch (Exception e) { fail("DEL-01", e.getMessage()); }
    }

    private static void testDeleteCustomer() {
        try {
            // Add a fresh customer with no invoices to delete
            String email = "deletetest_" + System.currentTimeMillis() + "@test.com";
            int delId = customerService.addCustomer("Delete Test User", email, "9123456780", "Delete Address");
            assertTrue("DEL-03: Temp customer added for delete test", delId > 0);
            boolean deleted = customerService.deleteCustomer(delId);
            assertTrue("DEL-04: Customer with no invoices deleted successfully", deleted);
            Customer check = customerService.getCustomerById(delId);
            assertFalse("DEL-05: Deleted customer no longer found", (check != null));
        } catch (Exception e) { fail("DEL-03", e.getMessage()); }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // TEST HELPERS
    // ══════════════════════════════════════════════════════════════════════════

    private static void section(String name) {
        System.out.println("\n┌─────────────────────────────────────────────────────────────┐");
        System.out.println("│ " + name);
        System.out.println("└─────────────────────────────────────────────────────────────┘");
    }

    private static void assertTrue(String name, boolean condition) {
        if (condition) {
            System.out.println("  ✅ PASS: " + name);
            passed++;
        } else {
            System.out.println("  ❌ FAIL: " + name);
            failed++;
            failures.add(name);
        }
    }

    private static void assertFalse(String name, boolean condition) {
        assertTrue(name, !condition);
    }

    private static void assertEquals(String name, int expected, int actual) {
        if (expected == actual) {
            System.out.println("  ✅ PASS: " + name);
            passed++;
        } else {
            System.out.println("  ❌ FAIL: " + name + " [expected=" + expected + ", actual=" + actual + "]");
            failed++;
            failures.add(name + " [expected=" + expected + ", actual=" + actual + "]");
        }
    }

    private static void assertEquals(String name, String expected, String actual) {
        if (expected.equals(actual)) {
            System.out.println("  ✅ PASS: " + name);
            passed++;
        } else {
            System.out.println("  ❌ FAIL: " + name + " [expected='" + expected + "', actual='" + actual + "']");
            failed++;
            failures.add(name + " [expected='" + expected + "', actual='" + actual + "']");
        }
    }

    private static void assertNotNull(String name, Object obj) {
        assertTrue(name, obj != null);
    }

    private static void assertNull(String name, Object obj) {
        assertTrue(name, obj == null);
    }

    private static void fail(String name) {
        System.out.println("  ❌ FAIL: " + name);
        failed++;
        failures.add(name);
    }

    private static void fail(String name, String reason) {
        System.out.println("  ❌ FAIL: " + name + " — " + reason);
        failed++;
        failures.add(name + " (" + reason + ")");
    }

    private static void skip(String name) {
        System.out.println("  ⚠️  SKIP: " + name);
    }

    private static void printFinalReport() {
        int total = passed + failed;
        System.out.println("\n╔══════════════════════════════════════════════════════════════╗");
        System.out.println("║                   FINAL TEST REPORT                          ║");
        System.out.println("╠══════════════════════════════════════════════════════════════╣");
        System.out.printf( "║  Total Tests  : %-45d║%n", total);
        System.out.printf( "║  ✅ PASSED   : %-45d║%n", passed);
        System.out.printf( "║  ❌ FAILED   : %-45d║%n", failed);
        System.out.printf( "║  Pass Rate   : %-44s ║%n",
                total > 0 ? String.format("%.1f%%", (passed * 100.0 / total)) : "N/A");
        System.out.println("╚══════════════════════════════════════════════════════════════╝");

        if (!failures.isEmpty()) {
            System.out.println("\n  FAILED TESTS:");
            for (String f : failures) {
                System.out.println("    • " + f);
            }
        } else {
            System.out.println("\n  🎉 ALL TESTS PASSED!");
        }

        System.out.println("\n  To run the actual application:");
        System.out.println("    mvn exec:java");
        System.out.println("  Or via JAR:");
        System.out.println("    java -jar target\\billbuddy-1.0.0-jar-with-dependencies.jar");
        System.out.println();

        // Exit with failure code if tests failed
        if (failed > 0) System.exit(1);
    }
}
