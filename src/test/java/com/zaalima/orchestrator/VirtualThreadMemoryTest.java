package com.zaalima.orchestrator;

import static org.junit.jupiter.api.Assertions.*;

import com.zaalima.orchestrator.config.VirtualThreadConfig;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

class VirtualThreadMemoryTest {

    private long usedMb() {
        Runtime r = Runtime.getRuntime();
        return (r.totalMemory() - r.freeMemory()) / (1024 * 1024);
    }

    private void gc() throws InterruptedException {
        System.gc();
        Thread.sleep(500);
        System.gc();
    }

    @Test
    void tenThousandTasksDoNotLeakMemory() throws Exception {
        gc();
        long before = usedMb();

        ExecutorService executor = new VirtualThreadConfig().agentExecutor();
        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) {
            futures.add(executor.submit(() -> {
                Thread.sleep(1000);
                return null;
            }));
        }
        Thread.sleep(500);
        long during = usedMb();
        int threadsDuring = ManagementFactory.getThreadMXBean().getThreadCount();

        for (Future<?> f : futures) {
            f.get();
        }
        executor.close();
        gc();
        long after = usedMb();

        System.out.println("MEMORY REPORT: 10,000 concurrent virtual-thread tasks");
        System.out.println("MEMORY REPORT: heap before = " + before + " MB");
        System.out.println("MEMORY REPORT: heap during = " + during + " MB");
        System.out.println("MEMORY REPORT: heap after GC = " + after + " MB");
        System.out.println("MEMORY REPORT: JVM platform threads during run = " + threadsDuring);

        assertTrue(threadsDuring < 200, "should not create thousands of platform threads");
        assertTrue(after - before < 50, "heap should return near baseline (no leak)");
    }
}