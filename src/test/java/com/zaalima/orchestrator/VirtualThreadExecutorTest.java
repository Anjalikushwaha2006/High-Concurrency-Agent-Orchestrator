package com.zaalima.orchestrator;

import org.junit.jupiter.api.Test;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class VirtualThreadExecutorTest {

    @Test
    void shouldRunAllTasks() {
        AtomicInteger counter = new AtomicInteger();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 10_000; i++) {
                executor.submit(counter::incrementAndGet);
            }
        }
        assertEquals(10_000, counter.get());
    }

    @Test
    void shouldUseVirtualThreads() throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Boolean> f = executor.submit(() -> Thread.currentThread().isVirtual());
            assertTrue(f.get());
        }
    }

    @Test
    void shouldBeThreadSafeWithSharedCounter() {
        AtomicInteger safeCounter = new AtomicInteger();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 50_000; i++) {
                executor.submit(safeCounter::incrementAndGet);
            }
        }
        assertEquals(50_000, safeCounter.get());
    }

    @Test
    void shouldHandleTaskFailureGracefully() throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<String> bad = executor.submit(() -> { throw new RuntimeException("fail"); });
            Future<String> good = executor.submit(() -> "ok");
            assertThrows(ExecutionException.class, bad::get);
            assertEquals("ok", good.get());
        }
    }
}