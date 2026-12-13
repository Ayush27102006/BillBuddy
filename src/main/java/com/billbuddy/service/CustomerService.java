package com.billbuddy.service;

import com.billbuddy.dao.CustomerDAO;
import com.billbuddy.exception.BusinessException;
import com.billbuddy.exception.NotFoundException;
import com.billbuddy.model.Customer;
import com.billbuddy.util.InputValidator;

import java.sql.SQLException;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Business rules for customers.
 *
 * <p>Unchanged public API: the console application calls
 * {@link #addCustomer(String, String, String, String)} exactly as before.
 * The web controllers reuse the very same methods.</p>
 */
public class CustomerService {

    private final CustomerDAO customerDAO = new CustomerDAO();

    public int addCustomer(String name, String email, String phone, String address) throws SQLException {
        validate(name, email, phone, address);
        if (customerDAO.emailExists(email, 0)) {
            throw new BusinessException("A customer with the email " + email + " already exists.");
        }
        return customerDAO.addCustomer(
                new Customer(name.trim(), email.trim().toLowerCase(), phone.trim(), address.trim()));
    }

    public List<Customer> getAllCustomers() throws SQLException {
        List<Customer> list = customerDAO.getAllCustomers();
        Collections.sort(list);   // Customer implements Comparable
        return list;
    }

    /** Sorted with a Comparator + lambda + Stream (syllabus). */
    public List<Customer> getCustomersSorted(String sortBy, String direction) throws SQLException {
        List<Customer> list = customerDAO.getCustomersWithStats();
        Comparator<Customer> comparator = switch (sortBy == null ? "name" : sortBy) {
            case "outstanding" -> Comparator.comparing(Customer::getOutstanding);
            case "invoices" -> Comparator.comparingInt(Customer::getInvoiceCount);
            case "created" -> Comparator.comparing(Customer::getCreatedAt,
                    Comparator.nullsLast(Comparator.naturalOrder()));
            default -> Comparator.comparing(Customer::getName, String.CASE_INSENSITIVE_ORDER);
        };
        if ("desc".equalsIgnoreCase(direction)) {
            comparator = comparator.reversed();
        }
        return list.stream().sorted(comparator).collect(Collectors.toList());
    }

    public Customer getCustomerById(int customerId) throws SQLException {
        if (customerId <= 0) {
            throw new BusinessException("Customer id must be a positive number.");
        }
        return customerDAO.getCustomerById(customerId);
    }

    public Customer requireCustomer(int customerId) throws SQLException {
        Customer customer = customerDAO.getCustomerById(customerId);
        if (customer == null) {
            throw new NotFoundException("Customer " + customerId + " was not found.");
        }
        return customer;
    }

    public List<Customer> searchByName(String name) throws SQLException {
        if (!InputValidator.isValidString(name)) {
            throw new BusinessException("Search text cannot be empty.");
        }
        return customerDAO.searchByName(name.trim());
    }

    public boolean updateCustomer(int customerId, String name, String email, String phone, String address)
            throws SQLException {
        validate(name, email, phone, address);
        if (customerDAO.getCustomerById(customerId) == null) {
            throw new NotFoundException("Customer " + customerId + " was not found.");
        }
        if (customerDAO.emailExists(email, customerId)) {
            throw new BusinessException("Another customer already uses the email " + email + ".");
        }
        return customerDAO.updateCustomer(
                new Customer(customerId, name.trim(), email.trim().toLowerCase(), phone.trim(), address.trim()));
    }

    public boolean deleteCustomer(int customerId) throws SQLException {
        if (customerDAO.getCustomerById(customerId) == null) {
            throw new NotFoundException("Customer " + customerId + " was not found.");
        }
        if (customerDAO.hasInvoices(customerId)) {
            throw new BusinessException(
                    "This customer has invoices and cannot be deleted. Cancel or reassign the invoices first.");
        }
        return customerDAO.deleteCustomer(customerId);
    }

    public java.math.BigDecimal getOutstandingBalance(int customerId) throws SQLException {
        return customerDAO.getOutstandingBalance(customerId);
    }

    private void validate(String name, String email, String phone, String address) {
        if (!InputValidator.isValidString(name)) {
            throw new BusinessException("Customer name is required.");
        }
        if (!InputValidator.isValidEmail(email)) {
            throw new BusinessException("Enter a valid email address, for example name@example.com.");
        }
        if (!InputValidator.isValidPhone(phone)) {
            throw new BusinessException("Enter a valid 10-digit Indian mobile number starting with 6-9.");
        }
        if (!InputValidator.isValidString(address)) {
            throw new BusinessException("Address is required.");
        }
    }
}
