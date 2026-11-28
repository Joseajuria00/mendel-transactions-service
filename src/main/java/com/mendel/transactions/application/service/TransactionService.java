package com.mendel.transactions.application.service;

import com.mendel.transactions.domain.exception.InvalidTransactionException;
import com.mendel.transactions.domain.exception.TransactionNotFoundException;
import com.mendel.transactions.domain.model.Transaction;
import com.mendel.transactions.domain.repository.TransactionRepository;
import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import org.springframework.stereotype.Service;

/**
 * Application service coordinating transaction persistence, hierarchy validation,
 * and transitive amount aggregation.
 */
@Service
public class TransactionService {

    private final TransactionRepository transactionRepository;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Lock readLock = lock.readLock();
    private final Lock writeLock = lock.writeLock();

    public TransactionService(TransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
    }

    /**
     * Creates or updates a transaction after verifying parent existence and acyclicity.
     *
     * @throws InvalidTransactionException if the transaction is invalid, its parent does not exist, or a cycle is formed
     */
    public void createOrUpdateTransaction(Long id, BigDecimal amount, String type, Long parentId) {
        Transaction transaction = new Transaction(id, amount, type, parentId);
        writeLock.lock();
        try {
            if (parentId != null) {
                if (!transactionRepository.existsById(parentId)) {
                    throw new InvalidTransactionException("Parent transaction not found: " + parentId);
                }
                validateNoCycle(id, parentId);
            }
            transactionRepository.save(transaction);
        } finally {
            writeLock.unlock();
        }
    }

    public List<Long> getTransactionIdsByType(String type) {
        readLock.lock();
        try {
            return transactionRepository.findIdsByType(type).stream()
                    .sorted()
                    .toList();
        } finally {
            readLock.unlock();
        }
    }

    /**
     * Computes the total amount of a transaction and all of its transitive descendants.
     *
     * @throws TransactionNotFoundException if no transaction exists with {@code transactionId}
     */
    public BigDecimal getTransitiveSum(Long transactionId) {
        readLock.lock();
        try {
            BigDecimal total = BigDecimal.ZERO;
            Deque<Long> queue = new ArrayDeque<>();
            Set<Long> visited = new HashSet<>();

            queue.add(transactionId);
            visited.add(transactionId);

            while (!queue.isEmpty()) {
                Long currentId = queue.poll();
                total = total.add(amountOf(currentId));
                for (Long childId : transactionRepository.findChildIdsByParentId(currentId)) {
                    if (visited.add(childId)) {
                        queue.add(childId);
                    }
                }
            }
            return total;
        } finally {
            readLock.unlock();
        }
    }

    private BigDecimal amountOf(Long id) {
        return transactionRepository.findById(id)
                .map(Transaction::amount)
                .orElseThrow(() -> new TransactionNotFoundException(id));
    }

    private void validateNoCycle(Long transactionId, Long parentId) {
        Long currentId = parentId;
        Set<Long> visited = new HashSet<>();
        while (currentId != null) {
            if (currentId.equals(transactionId)) {
                throw new InvalidTransactionException("Cyclic parent relationship detected");
            }
            if (!visited.add(currentId)) {
                break;
            }
            currentId = transactionRepository.findById(currentId)
                    .map(Transaction::parentId)
                    .orElse(null);
        }
    }
}
