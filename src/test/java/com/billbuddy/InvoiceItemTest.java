package com.billbuddy;

import com.billbuddy.model.InvoiceItem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Line-item arithmetic used by the invoice builder and PDF renderer. */
class InvoiceItemTest {

    @Test
    @DisplayName("quantity × unit price becomes the line subtotal")
    void calculatesSubtotal() {
        InvoiceItem item = new InvoiceItem();
        item.setQuantity(3);
        item.setUnitPrice(new BigDecimal("499.50"));
        item.calculateSubtotal();
        assertEquals(new BigDecimal("1498.50"), item.getSubtotal());
    }

    @Test
    void handlesSingleQuantity() {
        InvoiceItem item = new InvoiceItem(0, "Design", 1, new BigDecimal("2500.00"));
        item.calculateSubtotal();
        assertEquals(new BigDecimal("2500.00"), item.getSubtotal());
    }

    @Test
    void handlesZeroQuantity() {
        InvoiceItem item = new InvoiceItem();
        item.setQuantity(0);
        item.setUnitPrice(new BigDecimal("100.00"));
        item.calculateSubtotal();
        assertEquals(new BigDecimal("0.00"), item.getSubtotal());
    }
}
