package com.mendel.transactions.infrastructure.persistence;

import com.mendel.transactions.domain.model.Transaction;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryTransactionRepositoryTest {

    private InMemoryTransactionRepository repository;

    @BeforeEach
    void setUp() {
        repository = new InMemoryTransactionRepository();
    }

    @Test
    void saveAndFindById_persistsAndRetrievesTransaction() {
        Transaction transaction = new Transaction(10L, new BigDecimal("5000.00"), "cars", null);

        repository.save(transaction);

        assertTrue(repository.existsById(10L));
        Optional<Transaction> found = repository.findById(10L);
        assertTrue(found.isPresent());
        assertEquals(transaction, found.get());
    }

    @Test
    void findByIdAndExistsById_returnEmptyAndFalseForMissingId() {
        assertFalse(repository.existsById(999L));
        assertTrue(repository.findById(999L).isEmpty());
    }

    @Test
    void findIdsByType_returnsMatchingIdsAndEmptySetWhenNoneMatch() {
        repository.save(new Transaction(1L, new BigDecimal("100"), "cars", null));
        repository.save(new Transaction(2L, new BigDecimal("200"), "cars", 1L));
        repository.save(new Transaction(3L, new BigDecimal("300"), "shopping", 1L));

        Set<Long> carIds = repository.findIdsByType("cars");
        assertEquals(Set.of(1L, 2L), carIds);
        assertThrows(UnsupportedOperationException.class, () -> carIds.add(99L));

        Set<Long> unknownIds = repository.findIdsByType("travel");
        assertTrue(unknownIds.isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> unknownIds.add(99L));
    }

    @Test
    void findChildIdsByParentId_returnsDirectChildrenAndEmptySetWhenNoneExist() {
        repository.save(new Transaction(10L, new BigDecimal("5000"), "cars", null));
        repository.save(new Transaction(11L, new BigDecimal("10000"), "shopping", 10L));
        repository.save(new Transaction(12L, new BigDecimal("5000"), "shopping", 11L));

        Set<Long> childrenOf10 = repository.findChildIdsByParentId(10L);
        assertEquals(Set.of(11L), childrenOf10);
        assertThrows(UnsupportedOperationException.class, () -> childrenOf10.add(99L));

        Set<Long> childrenOf12 = repository.findChildIdsByParentId(12L);
        assertTrue(childrenOf12.isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> childrenOf12.add(99L));
    }

    @Test
    void save_existingIdUpdatesAmountAndReindexesTypeAndParentId() {
        repository.save(new Transaction(1L, new BigDecimal("100"), "cars", null));
        repository.save(new Transaction(2L, new BigDecimal("200"), "shopping", null));
        repository.save(new Transaction(10L, new BigDecimal("500"), "cars", 1L));

        Transaction updated = new Transaction(10L, new BigDecimal("750.50"), "groceries", 2L);
        repository.save(updated);

        assertEquals(Optional.of(updated), repository.findById(10L));
        assertEquals(Set.of(1L), repository.findIdsByType("cars"));
        assertEquals(Set.of(10L), repository.findIdsByType("groceries"));
        assertTrue(repository.findChildIdsByParentId(1L).isEmpty());
        assertEquals(Set.of(10L), repository.findChildIdsByParentId(2L));
    }

    @Test
    void save_removingParentIdCleansOldParentIndex() {
        repository.save(new Transaction(1L, new BigDecimal("100"), "cars", null));
        repository.save(new Transaction(2L, new BigDecimal("200"), "cars", 1L));

        repository.save(new Transaction(2L, new BigDecimal("200"), "cars", null));

        assertTrue(repository.findChildIdsByParentId(1L).isEmpty());
        assertEquals(Set.of(1L, 2L), repository.findIdsByType("cars"));
    }

    @Test
    void concurrentReadsAndWrites_maintainConsistentStateAndIndexes() throws Exception {
        int writerThreads = 4;
        int readerThreads = 4;
        int transactionsPerWriter = 100;
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Callable<Void>> tasks = new ArrayList<>();

        for (int w = 0; w < writerThreads; w++) {
            final int writerId = w;
            tasks.add(() -> {
                startLatch.await();
                for (int i = 0; i < transactionsPerWriter; i++) {
                    long id = (long) writerId * transactionsPerWriter + i + 1;
                    long parentId = (id % 2 == 0) ? 1L : 2L;
                    String type = (id % 3 == 0) ? "cars" : "shopping";
                    repository.save(new Transaction(id, BigDecimal.valueOf(id), type, id > 2 ? parentId : null));
                }
                return null;
            });
        }

        for (int r = 0; r < readerThreads; r++) {
            tasks.add(() -> {
                startLatch.await();
                for (int i = 0; i < transactionsPerWriter; i++) {
                    Set<Long> cars = repository.findIdsByType("cars");
                    Set<Long> shopping = repository.findIdsByType("shopping");
                    for (Long id : cars) {
                        assertTrue(repository.existsById(id));
                    }
                    for (Long id : shopping) {
                        assertTrue(repository.existsById(id));
                    }
                    repository.findChildIdsByParentId(1L);
                    repository.findChildIdsByParentId(2L);
                }
                return null;
            });
        }

        try (ExecutorService executor = Executors.newFixedThreadPool(writerThreads + readerThreads)) {
            List<Future<Void>> futures = new ArrayList<>();
            for (Callable<Void> task : tasks) {
                futures.add(executor.submit(task));
            }
            startLatch.countDown();
            for (Future<Void> future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
            executor.shutdown();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }

        int total = writerThreads * transactionsPerWriter;
        Set<Long> allCars = repository.findIdsByType("cars");
        Set<Long> allShopping = repository.findIdsByType("shopping");
        assertEquals(total, allCars.size() + allShopping.size());

        int expectedParent1Children = 0;
        int expectedParent2Children = 0;
        for (long id = 3; id <= total; id++) {
            if (id % 2 == 0) {
                expectedParent1Children++;
            } else {
                expectedParent2Children++;
            }
        }
        assertEquals(expectedParent1Children, repository.findChildIdsByParentId(1L).size());
        assertEquals(expectedParent2Children, repository.findChildIdsByParentId(2L).size());
    }
}
