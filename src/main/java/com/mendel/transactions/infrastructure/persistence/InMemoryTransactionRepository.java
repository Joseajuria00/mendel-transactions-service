package com.mendel.transactions.infrastructure.persistence;

import com.mendel.transactions.domain.model.Transaction;
import com.mendel.transactions.domain.repository.TransactionRepository;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import org.springframework.stereotype.Repository;

/**
 * In-memory {@link TransactionRepository} with secondary indexes by type and
 * parent ID to avoid full scans. Access is guarded by a read-write lock so the
 * indexes always stay consistent with the primary store.
 */
@Repository
public class InMemoryTransactionRepository implements TransactionRepository {

    private final Map<Long, Transaction> transactions = new HashMap<>();
    private final Map<String, Set<Long>> idsByType = new HashMap<>();
    private final Map<Long, Set<Long>> childIdsByParentId = new HashMap<>();

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private final Lock readLock = lock.readLock();
    private final Lock writeLock = lock.writeLock();

    @Override
    public void save(Transaction transaction) {
        Objects.requireNonNull(transaction, "Transaction must not be null");
        writeLock.lock();
        try {
            Transaction previous = transactions.put(transaction.id(), transaction);
            if (previous != null) {
                removeFromIndex(idsByType, previous.type(), previous.id());
                if (previous.parentId() != null) {
                    removeFromIndex(childIdsByParentId, previous.parentId(), previous.id());
                }
            }
            addToIndex(idsByType, transaction.type(), transaction.id());
            if (transaction.parentId() != null) {
                addToIndex(childIdsByParentId, transaction.parentId(), transaction.id());
            }
        } finally {
            writeLock.unlock();
        }
    }

    @Override
    public Optional<Transaction> findById(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        readLock.lock();
        try {
            return Optional.ofNullable(transactions.get(id));
        } finally {
            readLock.unlock();
        }
    }

    @Override
    public boolean existsById(Long id) {
        if (id == null) {
            return false;
        }
        readLock.lock();
        try {
            return transactions.containsKey(id);
        } finally {
            readLock.unlock();
        }
    }

    @Override
    public Set<Long> findIdsByType(String type) {
        if (type == null) {
            return Set.of();
        }
        readLock.lock();
        try {
            Set<Long> ids = idsByType.get(type);
            return ids == null ? Set.of() : Set.copyOf(ids);
        } finally {
            readLock.unlock();
        }
    }

    @Override
    public Set<Long> findChildIdsByParentId(Long parentId) {
        if (parentId == null) {
            return Set.of();
        }
        readLock.lock();
        try {
            Set<Long> childIds = childIdsByParentId.get(parentId);
            return childIds == null ? Set.of() : Set.copyOf(childIds);
        } finally {
            readLock.unlock();
        }
    }

    private <K> void addToIndex(Map<K, Set<Long>> index, K key, Long id) {
        index.computeIfAbsent(key, ignored -> new HashSet<>()).add(id);
    }

    private <K> void removeFromIndex(Map<K, Set<Long>> index, K key, Long id) {
        Set<Long> ids = index.get(key);
        if (ids != null) {
            ids.remove(id);
            if (ids.isEmpty()) {
                index.remove(key);
            }
        }
    }
}
