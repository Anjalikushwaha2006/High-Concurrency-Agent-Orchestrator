package com.zaalima.orchestrator;

import static org.junit.jupiter.api.Assertions.*;

import com.zaalima.orchestrator.config.VirtualThreadConfig;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VirtualThreadExecutorSafetyTest {

    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        executor = new VirtualThreadConfig().agentExecutor();
    }

    @AfterEach
    void tearDown() {
        executor.close();
    }

    @Test
    void tasksRunOnVirtualThreads() throws Exception {
        boolean isVirtual = executor.submit(() -> Thread.currentThread().isVirtual()).get();
        assertTrue(isVirtual);
    }

    @Test
    void tenThousandTasksAllComplete() throws Exception {
        AtomicInteger counter = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) {
            futures.add(executor.submit(counter::incrementAndGet));
        }
        for (Future<?> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        assertEquals(10_000, counter.get());
    }

    @Test
    void tenThousandSleepingTasksFinishQuickly() {
        // 10,000 tasks x 1s sleep. Virtual threads => ~1-3s. A 200-thread pool would take ~50s.
        assertTimeout(Duration.ofSeconds(10), () -> {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < 10_000; i++) {
                futures.add(executor.submit(() -> {
                    Thread.sleep(1000);
                    return null;
                }));
            }
            for (Future<?> f : futures) {
                f.get();
            }
        });
    }

    @Test
    void eachTaskGetsItsOwnThread() throws Exception {
        Set<Long> threadIds = ConcurrentHashMap.newKeySet();
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < 1_000; i++) {
            futures.add(executor.submit(() -> {
                threadIds.add(Thread.currentThread().threadId());
                Thread.sleep(200);
                return null;
            }));
        }
        for (Future<?> f : futures) {
            f.get();
        }
        assertEquals(1_000, threadIds.size());
    }

    @Test
    void oneFailingTaskDoesNotAffectOthers() throws Exception {
        AtomicInteger success = new AtomicInteger();
        List<Future<?>> good = new ArrayList<>();
        Future<?> bad = executor.submit(() -> {
            throw new IllegalStateException("boom");
        });
        for (int i = 0; i < 100; i++) {
            good.add(executor.submit(success::incrementAndGet));
        }
        for (Future<?> f : good) {
            f.get();
        }
        assertEquals(100, success.get());
        assertThrows(java.util.concurrent.ExecutionException.class, bad::get);
    }

    @Test
    void closeWaitsForRunningTasks() {
        AtomicInteger done = new AtomicInteger();
        for (int i = 0; i < 100; i++) {
            executor.submit(() -> {
                Thread.sleep(300);
                done.incrementAndGet();
                return null;
            });
        }
        executor.close(); // blocks until all tasks finish
        assertEquals(100, done.get());
    }
}