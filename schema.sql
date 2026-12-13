CREATE DATABASE IF NOT EXISTS billbuddy_db
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_bin;

USE billbuddy_db;

-- ---------------------------------------------------------------------------
-- 1. USERS
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS users (
    user_id        INT AUTO_INCREMENT PRIMARY KEY,
    username       VARCHAR(50)  NOT NULL,
    password       VARCHAR(255) NOT NULL,
    full_name      VARCHAR(100) NOT NULL,
    email          VARCHAR(150) NOT NULL,
    created_at     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    password_hash  VARCHAR(255) NULL,
    phone          VARCHAR(15)  NULL,
    address        TEXT         NULL,
    business_name  VARCHAR(150) NULL,
    business_address TEXT       NULL,
    business_phone VARCHAR(20)  NULL,
    business_email VARCHAR(150) NULL,
    gst_number     VARCHAR(30)  NULL,
    currency       VARCHAR(10)  NOT NULL DEFAULT 'INR',
    theme          VARCHAR(10)  NOT NULL DEFAULT 'dark',
    invoice_prefix VARCHAR(10)  NOT NULL DEFAULT 'INV',
    invoice_notes  TEXT         NULL,
    notify_email   TINYINT(1)   NOT NULL DEFAULT 1,
    notify_due_days INT         NOT NULL DEFAULT 7,
    updated_at     TIMESTAMP    NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    last_login_at  TIMESTAMP    NULL DEFAULT NULL,
    UNIQUE KEY username (username),
    UNIQUE KEY email (email),
    KEY idx_users_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 2. CATEGORIES  (income / expense, per user)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS categories (
    category_id   INT AUTO_INCREMENT PRIMARY KEY,
    category_name VARCHAR(100) NOT NULL,
    category_type ENUM('INCOME','EXPENSE') NOT NULL,
    created_at    TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    user_id       INT NOT NULL DEFAULT 1,
    color         VARCHAR(20) DEFAULT '#7C5CFC',
    icon          VARCHAR(50) DEFAULT NULL,
    UNIQUE KEY uk_category_user_name_type (user_id, category_name, category_type),
    KEY idx_category_type (category_type),
    KEY idx_categories_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 3. TRANSACTIONS  (the personal ledger)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS transactions (
    transaction_id   INT AUTO_INCREMENT PRIMARY KEY,
    user_id          INT NOT NULL DEFAULT 1,
    category_id      INT NOT NULL,
    transaction_type ENUM('INCOME','EXPENSE') NOT NULL,
    amount           DECIMAL(10,2) NOT NULL,
    description      VARCHAR(255) DEFAULT NULL,
    transaction_date DATE NOT NULL,
    created_at       TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    payment_method   VARCHAR(20) DEFAULT NULL,
    notes            TEXT,
    KEY idx_transaction_type (transaction_type),
    KEY idx_transaction_date (transaction_date),
    KEY idx_transaction_category (category_id),
    KEY idx_transactions_user_date (user_id, transaction_date),
    CONSTRAINT fk_transactions_user FOREIGN KEY (user_id)
        REFERENCES users (user_id) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_transactions_category FOREIGN KEY (category_id)
        REFERENCES categories (category_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT chk_transactions_amount CHECK (amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 4. CUSTOMERS
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS customers (
    customer_id INT AUTO_INCREMENT PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    email       VARCHAR(150) NOT NULL,
    phone       VARCHAR(15)  NOT NULL,
    address     TEXT         NOT NULL,
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    user_id     INT NOT NULL DEFAULT 1,
    UNIQUE KEY uk_customer_user_email (user_id, email),
    KEY idx_customer_email (email),
    KEY idx_customer_name (name),
    KEY idx_customers_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 5. INVOICES
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS invoices (
    invoice_id     INT AUTO_INCREMENT PRIMARY KEY,
    invoice_number VARCHAR(30) NOT NULL,
    customer_id    INT NOT NULL,
    subtotal       DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    discount       DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    gst_amount     DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    total_amount   DECIMAL(10,2) NOT NULL,
    amount_paid    DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    invoice_date   DATE NOT NULL,
    due_date       DATE NOT NULL,
    status         ENUM('DRAFT','UNPAID','PARTIALLY_PAID','PAID','CANCELLED') NOT NULL DEFAULT 'UNPAID',
    user_id        INT NOT NULL DEFAULT 1,
    gst_percent    DECIMAL(5,2) NOT NULL DEFAULT 0.00,
    notes          TEXT,
    UNIQUE KEY uk_invoice_user_number (user_id, invoice_number),
    KEY idx_invoice_number (invoice_number),
    KEY idx_invoice_customer (customer_id),
    KEY idx_invoice_date (invoice_date),
    KEY idx_invoice_status (status),
    KEY idx_invoices_user_date (user_id, invoice_date),
    CONSTRAINT fk_invoices_customer FOREIGN KEY (customer_id)
        REFERENCES customers (customer_id) ON DELETE RESTRICT ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 6. INVOICE ITEMS
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS invoice_items (
    item_id    INT AUTO_INCREMENT PRIMARY KEY,
    invoice_id INT NOT NULL,
    item_name  VARCHAR(200) NOT NULL,
    quantity   INT NOT NULL,
    unit_price DECIMAL(10,2) NOT NULL,
    subtotal   DECIMAL(10,2) NOT NULL,
    KEY idx_item_invoice (invoice_id),
    CONSTRAINT fk_items_invoice FOREIGN KEY (invoice_id)
        REFERENCES invoices (invoice_id) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT chk_items_quantity CHECK (quantity > 0),
    CONSTRAINT chk_items_price CHECK (unit_price > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 7. PAYMENTS
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS payments (
    payment_id       INT AUTO_INCREMENT PRIMARY KEY,
    invoice_id       INT NOT NULL,
    amount           DECIMAL(10,2) NOT NULL,
    payment_method   ENUM('CASH','UPI','CARD','DEBIT_CARD','CREDIT_CARD','BANK_TRANSFER') NOT NULL,
    payment_date     DATE NOT NULL,
    user_id          INT NOT NULL DEFAULT 1,
    reference_number VARCHAR(100) DEFAULT NULL,
    notes            TEXT,
    UNIQUE KEY uk_payment_dedupe (invoice_id, amount, payment_date, payment_method),
    KEY idx_payment_invoice (invoice_id),
    KEY idx_payment_date (payment_date),
    KEY idx_payments_user_date (user_id, payment_date),
    CONSTRAINT fk_payments_invoice FOREIGN KEY (invoice_id)
        REFERENCES invoices (invoice_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT chk_payments_amount CHECK (amount > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 8. RECURRING BILLS
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS bills (
    bill_id        INT AUTO_INCREMENT PRIMARY KEY,
    user_id        INT NOT NULL DEFAULT 1,
    bill_name      VARCHAR(100) NOT NULL,
    category       VARCHAR(50) DEFAULT NULL,
    amount         DECIMAL(10,2) NOT NULL,
    frequency      VARCHAR(20) NOT NULL DEFAULT 'MONTHLY',
    recurring      TINYINT(1) NOT NULL DEFAULT 1,
    due_date       DATE NOT NULL,
    next_due_date  DATE DEFAULT NULL,
    last_paid_date DATE DEFAULT NULL,
    status         VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    payment_method VARCHAR(20) DEFAULT NULL,
    auto_generate  TINYINT(1) NOT NULL DEFAULT 1,
    notes          TEXT,
    created_at     TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     TIMESTAMP NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_bills_user_due (user_id, next_due_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- 9. REMINDERS  (notification centre; unique key makes the scan idempotent)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS reminders (
    reminder_id     INT AUTO_INCREMENT PRIMARY KEY,
    user_id         INT NOT NULL DEFAULT 1,
    bill_id         INT DEFAULT NULL,
    invoice_id      INT DEFAULT NULL,
    reminder_date   DATE NOT NULL,
    reminder_type   VARCHAR(30) NOT NULL DEFAULT 'BILL_DUE',
    reminder_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    sent_at         DATETIME DEFAULT NULL,
    read_at         DATETIME DEFAULT NULL,
    title           VARCHAR(150) DEFAULT NULL,
    message         TEXT,
    link            VARCHAR(200) DEFAULT NULL,
    amount          DECIMAL(12,2) DEFAULT NULL,
    UNIQUE KEY uk_reminder_dedupe (user_id, invoice_id, bill_id, reminder_date, reminder_type),
    KEY idx_reminders_user (user_id, reminder_date),
    KEY idx_reminders_read (user_id, read_at),
    CONSTRAINT fk_reminders_invoice FOREIGN KEY (invoice_id)
        REFERENCES invoices (invoice_id) ON DELETE CASCADE,
    CONSTRAINT fk_reminders_bill FOREIGN KEY (bill_id)
        REFERENCES bills (bill_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ---------------------------------------------------------------------------
-- Verification
-- ---------------------------------------------------------------------------
SELECT 'fresh install complete' AS status,
       (SELECT COUNT(*) FROM information_schema.tables
        WHERE table_schema = 'billbuddy_db') AS table_count;
