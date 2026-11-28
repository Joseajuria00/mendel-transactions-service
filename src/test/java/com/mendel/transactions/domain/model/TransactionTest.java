package com.mendel.transactions.domain.model;

import com.mendel.transactions.domain.exception.InvalidTransactionException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TransactionTest {

    @Test
    void constructor_acceptsAmountsWithinAllowedScale() {
        BigDecimal scale350 = BigDecimal.ONE.movePointLeft(350);
        BigDecimal largeExponent = new BigDecimal("1e40");
        BigDecimal highPrecision = new BigDecimal("0.30000000000000004");

        assertEquals(scale350, new Transaction(1L, scale350, "cars", null).amount());
        assertEquals(largeExponent, new Transaction(2L, largeExponent, "cars", null).amount());
        assertEquals(highPrecision, new Transaction(3L, highPrecision, "cars", null).amount());
    }

    @Test
    void constructor_rejectsAmountsOutsideAllowedScale() {
        BigDecimal scale351 = BigDecimal.ONE.movePointLeft(351);
        BigDecimal extremeExponent = new BigDecimal("1e2147483648");

        assertThrows(
                InvalidTransactionException.class,
                () -> new Transaction(1L, scale351, "cars", null)
        );
        assertThrows(
                InvalidTransactionException.class,
                () -> new Transaction(2L, extremeExponent, "cars", null)
        );
    }
}
