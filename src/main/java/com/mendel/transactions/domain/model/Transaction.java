package com.mendel.transactions.domain.model;

import com.mendel.transactions.domain.exception.InvalidTransactionException;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * Immutable domain representation of a financial transaction.
 *
 * @param id       unique identifier of the transaction (required)
 * @param amount   monetary amount with arbitrary precision (required)
 * @param type     category/type of the transaction (required, non-blank)
 * @param parentId optional identifier of the parent transaction (nullable, cannot equal id)
 */
public record Transaction(
        Long id,
        BigDecimal amount,
        String type,
        Long parentId
) {

    public static final int MIN_SCALE = -350;
    public static final int MAX_SCALE = 350;

    public Transaction {
        if (id == null) {
            throw new InvalidTransactionException("Transaction id must not be null");
        }
        if (amount == null) {
            throw new InvalidTransactionException("Transaction amount must not be null");
        }
        if (amount.scale() < MIN_SCALE || amount.scale() > MAX_SCALE) {
            throw new InvalidTransactionException(
                    "Transaction amount scale must be between " + MIN_SCALE + " and " + MAX_SCALE);
        }
        if (type == null || type.isBlank()) {
            throw new InvalidTransactionException("Transaction type must not be null or blank");
        }
        if (Objects.equals(id, parentId)) {
            throw new InvalidTransactionException("Transaction parentId cannot be equal to its own id");
        }
    }
}
