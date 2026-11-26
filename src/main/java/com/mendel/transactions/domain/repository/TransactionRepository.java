package com.mendel.transactions.domain.repository;

import com.mendel.transactions.domain.model.Transaction;
import java.util.Optional;
import java.util.Set;

/**
 * Port for persisting and querying transactions in the domain layer.
 */
public interface TransactionRepository {

    void save(Transaction transaction);

    Optional<Transaction> findById(Long id);

    boolean existsById(Long id);

    Set<Long> findIdsByType(String type);

    Set<Long> findChildIdsByParentId(Long parentId);
}
