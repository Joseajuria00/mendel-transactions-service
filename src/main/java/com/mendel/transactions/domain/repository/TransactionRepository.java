package com.mendel.transactions.domain.repository;

import com.mendel.transactions.domain.model.Transaction;
import java.util.Optional;
import java.util.Set;

/**
 * Port for persisting and querying transactions in the domain layer.
 */
public interface TransactionRepository {

    /** Persists a transaction, replacing any existing entry with the same ID. */
    void save(Transaction transaction);

    Optional<Transaction> findById(Long id);

    boolean existsById(Long id);

    /** Returns an immutable snapshot of transaction IDs with the given type, or an empty set. */
    Set<Long> findIdsByType(String type);

    /** Returns an immutable snapshot of direct child IDs for the given parent ID, or an empty set. */
    Set<Long> findChildIdsByParentId(Long parentId);
}
