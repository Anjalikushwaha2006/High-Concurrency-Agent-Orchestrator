package com.zaalima.orchestrator;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;

class StructuredTaskRunnerTest {

    private final StructuredTaskRunner runner = new StructuredTaskRunner();

    private static boolean hasCause(Throwable t, Class<? extends Throwable> type) {
        while (t != null) {
            if (type.isInstance(t)) return true;
            t = t.getCause();
        }
        return false;
    }

    @Test
    void allTasksSucceed() throws Exception {
        List<Callable<String>> tasks = List.of(() -> "A", () -> "B", () -> "C");
        assertEquals(List.of("A", "B", "C"), runner.runAll(tasks, Duration.ofSeconds(2)));
    }

    @Test
    void oneFailureCancelsOthers() {
        CountDownLatch slowStarted = new CountDownLatch(1);
        AtomicBoolean slowCancelled = new AtomicBoolean(false);

        List<Callable<String>> tasks = List.of(
                () -> {
                    slowStarted.await();
                    throw new IllegalStateException("boom");
                },
                () -> {
                    slowStarted.countDown();
                    try {
                        Thread.sleep(5000);
                    } catch (InterruptedException e) {
                        slowCancelled.set(true);
                        throw e;
                    }
                    return "late";
                });

        Exception ex = assertThrows(Exception.class,
                () -> runner.runAll(tasks, Duration.ofSeconds(10)));
        assertTrue(hasCause(ex, IllegalStateException.class));
        assertTrue(slowCancelled.get(), "slow task should be cancelled when the other fails");
    }

    @Test
    void timeoutThrows() {
        List<Callable<String>> tasks = List.of(() -> { Thread.sleep(5000); return "x"; });
        assertThrows(Exception.class,
                () -> runner.runAll(tasks, Duration.ofMillis(200)));
    }

    @Test
    void firstSuccessWins() throws Exception {
        CountDownLatch slowStarted = new CountDownLatch(1);
        AtomicBoolean slowCancelled = new AtomicBoolean(false);

        List<Callable<String>> tasks = List.of(
                () -> {
                    slowStarted.countDown();
                    try {
                        Thread.sleep(5000);
                    } catch (InterruptedException e) {
                        slowCancelled.set(true);
                        throw e;
                    }
                    return "slow";
                },
                () -> {
                    slowStarted.await();
                    return "fast";
                });

        assertEquals("fast", runner.runFirst(tasks, Duration.ofSeconds(10)));
        assertTrue(slowCancelled.get(), "slow task should be cancelled after first success");
    }
}