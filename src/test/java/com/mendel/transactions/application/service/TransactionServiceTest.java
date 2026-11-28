package com.mendel.transactions.application.service;

import com.mendel.transactions.domain.exception.InvalidTransactionException;
import com.mendel.transactions.domain.exception.TransactionNotFoundException;
import com.mendel.transactions.infrastructure.persistence.InMemoryTransactionRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransactionServiceTest {

    private TransactionService service;

    @BeforeEach
    void setUp() {
        service = new TransactionService(new InMemoryTransactionRepository());
    }

    @Test
    void createOrUpdateTransaction_createsRootAndChildTransactions() {
        service.createOrUpdateTransaction(2L, new BigDecimal("250.00"), "cars", null);
        service.createOrUpdateTransaction(1L, new BigDecimal("100.00"), "cars", null);

        assertEquals(List.of(1L, 2L), service.getTransactionIdsByType("cars"));
        assertTrue(service.getTransactionIdsByType("unknown").isEmpty());
    }

    @Test
    void getTransitiveSum_calculatesChainSumsFromSpecExample() {
        service.createOrUpdateTransaction(10L, new BigDecimal("5000"), "cars", null);
        service.createOrUpdateTransaction(11L, new BigDecimal("10000"), "shopping", 10L);
        service.createOrUpdateTransaction(12L, new BigDecimal("5000"), "shopping", 11L);

        assertEquals(0, new BigDecimal("20000").compareTo(service.getTransitiveSum(10L)));
        assertEquals(0, new BigDecimal("15000").compareTo(service.getTransitiveSum(11L)));
        assertEquals(0, new BigDecimal("5000").compareTo(service.getTransitiveSum(12L)));
    }

    @Test
    void getTransitiveSum_handlesMultiBranchTreeWithDecimalPrecision() {
        service.createOrUpdateTransaction(1L, new BigDecimal("0.10"), "root", null);
        service.createOrUpdateTransaction(2L, new BigDecimal("0.20"), "branch", 1L);
        service.createOrUpdateTransaction(3L, new BigDecimal("100.33"), "branch", 1L);
        service.createOrUpdateTransaction(4L, new BigDecimal("10.55"), "leaf", 2L);
        service.createOrUpdateTransaction(5L, new BigDecimal("20.02"), "leaf", 2L);
        service.createOrUpdateTransaction(6L, new BigDecimal("5.10"), "leaf", 3L);

        assertEquals(new BigDecimal("136.30"), service.getTransitiveSum(1L));
        assertEquals(new BigDecimal("30.77"), service.getTransitiveSum(2L));
        assertEquals(new BigDecimal("105.43"), service.getTransitiveSum(3L));
    }

    @Test
    void createOrUpdateTransaction_throwsWhenParentDoesNotExist() {
        InvalidTransactionException exception = assertThrows(
                InvalidTransactionException.class,
                () -> service.createOrUpdateTransaction(10L, new BigDecimal("500"), "cars", 999L)
        );
        assertTrue(exception.getMessage().contains("999"));
    }

    @Test
    void createOrUpdateTransaction_throwsWhenCycleIsDetected() {
        service.createOrUpdateTransaction(10L, new BigDecimal("5000"), "cars", null);
        service.createOrUpdateTransaction(11L, new BigDecimal("10000"), "shopping", 10L);
        service.createOrUpdateTransaction(12L, new BigDecimal("2000"), "shopping", 11L);

        assertThrows(
                InvalidTransactionException.class,
                () -> service.createOrUpdateTransaction(10L, new BigDecimal("5000"), "cars", 11L)
        );
        assertThrows(
                InvalidTransactionException.class,
                () -> service.createOrUpdateTransaction(10L, new BigDecimal("5000"), "cars", 12L)
        );
    }

    @Test
    void getTransitiveSum_throwsWhenTransactionDoesNotExist() {
        assertThrows(TransactionNotFoundException.class, () -> service.getTransitiveSum(999L));
    }

    @Test
    void createOrUpdateTransaction_reparentingUpdatesTransitiveSums() {
        service.createOrUpdateTransaction(1L, new BigDecimal("100"), "root", null);
        service.createOrUpdateTransaction(2L, new BigDecimal("200"), "root", null);
        service.createOrUpdateTransaction(3L, new BigDecimal("50"), "child", 1L);
        service.createOrUpdateTransaction(4L, new BigDecimal("25"), "grandchild", 3L);

        assertEquals(new BigDecimal("175"), service.getTransitiveSum(1L));
        assertEquals(new BigDecimal("200"), service.getTransitiveSum(2L));

        service.createOrUpdateTransaction(3L, new BigDecimal("50"), "child", 2L);

        assertEquals(new BigDecimal("100"), service.getTransitiveSum(1L));
        assertEquals(new BigDecimal("275"), service.getTransitiveSum(2L));
    }

    @Test
    void concurrentCrossWrites_neverCreateCycleInRepository() throws Exception {
        for (int round = 0; round < 50; round++) {
            InMemoryTransactionRepository repository = new InMemoryTransactionRepository();
            TransactionService concurrentService = new TransactionService(repository);
            concurrentService.createOrUpdateTransaction(1L, new BigDecimal("100"), "a", null);
            concurrentService.createOrUpdateTransaction(2L, new BigDecimal("200"), "b", null);

            CountDownLatch startLatch = new CountDownLatch(1);
            AtomicInteger rejected = new AtomicInteger(0);

            try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
                Future<?> first = executor.submit(() -> {
                    startLatch.await();
                    try {
                        concurrentService.createOrUpdateTransaction(1L, new BigDecimal("100"), "a", 2L);
                    } catch (InvalidTransactionException ignored) {
                        rejected.incrementAndGet();
                    }
                    return null;
                });
                Future<?> second = executor.submit(() -> {
                    startLatch.await();
                    try {
                        concurrentService.createOrUpdateTransaction(2L, new BigDecimal("200"), "b", 1L);
                    } catch (InvalidTransactionException ignored) {
                        rejected.incrementAndGet();
                    }
                    return null;
                });

                startLatch.countDown();
                first.get(5, TimeUnit.SECONDS);
                second.get(5, TimeUnit.SECONDS);
                executor.shutdown();
                assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
            }

            assertEquals(1, rejected.get());
            Long parentOf1 = repository.findById(1L).orElseThrow().parentId();
            Long parentOf2 = repository.findById(2L).orElseThrow().parentId();
            assertNotEquals(parentOf1 == null ? -1L : parentOf1, parentOf2 == null ? -1L : parentOf2);
            assertTrue((parentOf1 == null && Long.valueOf(1L).equals(parentOf2))
                    || (parentOf2 == null && Long.valueOf(2L).equals(parentOf1)));
        }
    }

    @Test
    void getTransitiveSum_remainsConsistentDuringConcurrentReparenting() throws Exception {
        service.createOrUpdateTransaction(1L, new BigDecimal("100"), "root", null);
        service.createOrUpdateTransaction(2L, new BigDecimal("100"), "branch", 1L);
        service.createOrUpdateTransaction(3L, new BigDecimal("100"), "branch", 1L);
        service.createOrUpdateTransaction(4L, new BigDecimal("500"), "leaf", 3L);

        int iterations = 2000;
        CountDownLatch startLatch = new CountDownLatch(1);

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<?> writer = executor.submit(() -> {
                startLatch.await();
                for (int i = 0; i < iterations; i++) {
                    long parentId = (i % 2 == 0) ? 2L : 3L;
                    service.createOrUpdateTransaction(4L, new BigDecimal("500"), "leaf", parentId);
                }
                return null;
            });

            Future<?> reader = executor.submit(() -> {
                startLatch.await();
                for (int i = 0; i < iterations; i++) {
                    BigDecimal sum = service.getTransitiveSum(1L);
                    assertEquals(new BigDecimal("800"), sum);
                }
                return null;
            });

            startLatch.countDown();
            writer.get(15, TimeUnit.SECONDS);
            reader.get(15, TimeUnit.SECONDS);
            executor.shutdown();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test
    @Timeout(5)
    void getTransitiveSum_handlesDeepChainWithoutStackOverflow() {
        int depth = 5000;
        for (long i = 1; i <= depth; i++) {
            Long parentId = (i == 1) ? null : i - 1;
            service.createOrUpdateTransaction(i, BigDecimal.ONE, "chain", parentId);
        }

        assertEquals(BigDecimal.valueOf(depth), service.getTransitiveSum(1L));
    }
}
