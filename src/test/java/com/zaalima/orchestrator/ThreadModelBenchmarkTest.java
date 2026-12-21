package com.zaalima.orchestrator;

import static org.junit.jupiter.api.Assertions.*;

import com.zaalima.orchestrator.config.VirtualThreadConfig;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class ThreadModelBenchmarkTest {

    private static final int PLATFORM_POOL_SIZE = 200;
    private static final AtomicLong SINK = new AtomicLong();

    private record Result(String model, String workload, int tasks, long millis,
                          double throughput, long extraHeapMb, int peakThreads) {}

    private long usedMb() {
        Runtime r = Runtime.getRuntime();
        return (r.totalMemory() - r.freeMemory()) / (1024 * 1024);
    }

    private Result run(String model, String workload, int tasks,
                       Callable<Void> work, Supplier<ExecutorService> factory) throws Exception {
        System.gc();
        Thread.sleep(300);
        long baseHeap = usedMb();
        AtomicLong peakHeap = new AtomicLong(baseHeap);
        AtomicInteger peakThreads = new AtomicInteger(0);

        Thread sampler = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                peakHeap.accumulateAndGet(usedMb(), Math::max);
                peakThreads.accumulateAndGet(ManagementFactory.getThreadMXBean().getThreadCount(), Math::max);
                try {
                    Thread.sleep(10);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        sampler.setDaemon(true);
        sampler.start();

        ExecutorService executor = factory.get();
        long start = System.nanoTime();
        List<Future<Void>> futures = new ArrayList<>();
        for (int i = 0; i < tasks; i++) {
            futures.add(executor.submit(work));
        }
        for (Future<Void> f : futures) {
            f.get();
        }
        long millis = Math.max(1, (System.nanoTime() - start) / 1_000_000);
        executor.close();
        sampler.interrupt();

        double throughput = tasks / (millis / 1000.0);
        return new Result(model, workload, tasks, millis, throughput,
                peakHeap.get() - baseHeap, peakThreads.get());
    }

    private final Callable<Void> ioWork = () -> {
        Thread.sleep(100); // simulates a blocking call (DB / network / agent call)
        return null;
    };

    private final Callable<Void> cpuWork = () -> {
        double s = 0;
        for (int i = 1; i < 2_000_000; i++) {
            s += Math.sqrt(i);
        }
        SINK.addAndGet((long) s);
        return null;
    };

    @Test
    void compareVirtualThreadsWithPlatformThreads() throws Exception {
        Supplier<ExecutorService> virtual = () -> new VirtualThreadConfig().agentExecutor();
        Supplier<ExecutorService> platform = () -> Executors.newFixedThreadPool(PLATFORM_POOL_SIZE);

        // warm-up (not reported)
        run("virtual", "warmup", 200, ioWork, virtual);
        run("platform", "warmup", 200, ioWork, platform);

        List<Result> results = new ArrayList<>();
        for (int tasks : new int[] {100, 1_000, 10_000}) {
            results.add(run("virtual", "IO-bound (100 ms blocking)", tasks, ioWork, virtual));
            results.add(run("platform", "IO-bound (100 ms blocking)", tasks, ioWork, platform));
        }
        results.add(run("virtual", "CPU-bound", 1_000, cpuWork, virtual));
        results.add(run("platform", "CPU-bound", 1_000, cpuWork, platform));

        System.out.println("BENCHMARK | model | workload | tasks | time_ms | tasks_per_sec | extra_heap_mb | peak_jvm_threads");
        for (Result r : results) {
            System.out.printf("BENCHMARK | %s | %s | %d | %d | %.0f | %d | %d%n",
                    r.model(), r.workload(), r.tasks(), r.millis(),
                    r.throughput(), r.extraHeapMb(), r.peakThreads());
        }

        Result v = results.get(4); // virtual, IO-bound, 10,000
        Result p = results.get(5); // platform, IO-bound, 10,000
        assertTrue(v.millis() < p.millis(),
                "virtual threads should finish 10,000 blocking tasks faster than a 200-thread pool");
    }
}