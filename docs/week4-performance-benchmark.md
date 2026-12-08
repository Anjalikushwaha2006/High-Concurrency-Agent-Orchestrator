# Week 4: Performance Benchmarking (Virtual Threads vs Platform Threads)

**Author:** Sumaya Afrin A (Member 1)
**Environment:** Java 21, Spring Boot 4.1.2, GitHub Codespaces (shared, limited CPU)
**Benchmark code:** `src/test/java/com/zaalima/orchestrator/ThreadModelBenchmarkTest.java`

## 1. Method

| | Virtual-thread model | Platform-thread model (legacy) |
|---|---|---|
| Executor | `VirtualThreadConfig.agentExecutor()` (`newVirtualThreadPerTaskExecutor`) | `Executors.newFixedThreadPool(200)` |

- **IO-bound workload:** each task blocks for 100 ms (`Thread.sleep(100)`), simulating a database, network or agent call. Run with 100, 1,000 and 10,000 concurrent tasks.
- **CPU-bound workload:** each task computes 2,000,000 `Math.sqrt` operations. Run with 1,000 tasks.
- A warm-up run was executed first and is not reported. `System.gc()` was called before each run.
- Metrics: total time, throughput (tasks per second), extra heap used (peak minus baseline, sampled every 10 ms) and peak JVM thread count.

## 2. Results

| Workload | Tasks | Model | Time (ms) | Throughput (tasks/s) | Extra heap (MB) | Peak JVM threads |
|---|---|---|---|---|---|---|
| IO-bound | 100 | Virtual | 102 | 980 | 1 | 12 |
| IO-bound | 100 | Platform | 116 | 862 | 6 | 112 |
| IO-bound | 1,000 | Virtual | 116 | 8,621 | 2 | 12 |
| IO-bound | 1,000 | Platform | 527 | 1,898 | 11 | 212 |
| IO-bound | 10,000 | Virtual | 487 | 20,534 | 24 | 12 |
| IO-bound | 10,000 | Platform | 5,027 | 1,989 | 6 | 212 |
| CPU-bound | 1,000 | Virtual | 6,408 | 156 | 1 | 12 |
| CPU-bound | 1,000 | Platform | 6,293 | 159 | 4 | 212 |

Speed-up of virtual threads on IO-bound work: about 1.1x (100 tasks), 4.5x (1,000 tasks) and 10.3x (10,000 tasks).

## 3. Throughput Analysis

- **IO-bound:** the platform model is capped by its pool size. With 200 threads and a 100 ms blocking call, the maximum is about 200 / 0.1 s = 2,000 tasks/s, which matches the measured 1,898 to 1,989 tasks/s. Virtual threads have no such cap, so throughput grows with the number of tasks (980 to 20,534 tasks/s).
- **Small load (100 tasks):** both models are almost equal, because 100 tasks fit within the 200-thread pool. Virtual threads only pay off once concurrency exceeds the pool size.
- **CPU-bound:** both models are equal (6,408 ms vs 6,293 ms, about 2% difference, within run-to-run noise). The CPU cores are the limit, so virtual threads give no benefit.

## 4. Memory and Resource Analysis

- **Thread count:** virtual threads stayed at 12 JVM threads for every workload (base JVM threads plus a few carrier threads), even with 10,000 concurrent tasks. The platform model created 112 to 212 threads. Each platform thread reserves its own OS stack, which is not counted in the heap numbers above.
- **Heap:** the heap difference is small in absolute terms. At 10,000 tasks the virtual model used more heap (24 MB vs 6 MB), because all 10,000 blocked tasks exist at the same time (about 2 KB each), while the platform model only keeps 200 tasks running at once and queues the rest. The heap measurement does not include platform-thread stack memory, so it understates the platform model's real memory cost.
- The Week 3 memory test showed the heap returns near its baseline after tasks finish, so no leak was seen.

## 5. Bottlenecks and Observations

1. A fixed platform pool is a throughput bottleneck for blocking workloads. Raising the pool size would raise memory and context-switching cost.
2. For CPU-bound work, the number of CPU cores is the bottleneck for both models.
3. Virtual threads scale with the number of tasks, but total time is still above the ideal 100 ms (487 ms for 10,000 tasks) because of scheduling overhead and limited carrier threads.
4. Avoid blocking inside `synchronized` blocks on virtual threads (pinning, see the Week 3 report). Use `ReentrantLock` instead.

## 6. Conclusion and Recommendation

- Use virtual threads for IO-bound agent work (remote calls, Redis, gRPC). They gave about 10x higher throughput at 10,000 concurrent tasks with a constant small number of JVM threads.
- For CPU-heavy work, use a bounded pool sized to the CPU cores; virtual threads do not make it faster.

**Limitations:** results come from a single run on a shared Codespace and vary between runs (for example, 10,000 IO tasks took 424 ms in one run and 487 ms in another). Heap is measured with `Runtime` and is approximate.