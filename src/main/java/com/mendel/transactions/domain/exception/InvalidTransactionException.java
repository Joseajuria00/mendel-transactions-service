package com.mendel.transactions.domain.exception;

/**
 * Exception thrown when a transaction violates domain invariants or business rules.
 */
public class InvalidTransactionException extends RuntimeException {

    public InvalidTransactionException(String message) {
        super(message);
    }

    public InvalidTransactionException(String message, Throwable cause) {
        super(message, cause);
    }
}
