# Week 3: Virtual Thread Safety and Performance Report

**Author:** Sumaya Afrin A (Member 1)
**Environment:** Java 21, Spring Boot 4.1.2, GitHub Codespaces
**Code under test:** `VirtualThreadConfig.agentExecutor()` (`Executors.newVirtualThreadPerTaskExecutor()`)

## 1. Automated Virtual Thread Test Suite

| Test class | Tests | Purpose |
|---|---|---|
| `VirtualThreadExecutorSafetyTest` | 6 | Executor correctness, concurrency and stress |
| `VirtualThreadPinningTest` | 2 | Thread-pinning investigation using JFR |
| `VirtualThreadMemoryTest` | 1 | Memory and resource usage |

`VirtualThreadExecutorSafetyTest` checks:
- Tasks run on virtual threads (`Thread.isVirtual()`).
- 10,000 tasks all complete (thread-safe `AtomicInteger` counter equals 10,000).
- 10,000 tasks that each sleep 1 second finish within 10 seconds (stress/time-bound test).
- 1,000 concurrent tasks each get their own thread.
- One failing task does not affect the other tasks.
- `close()` waits for all running tasks to finish.

Result: all tests pass (`BUILD SUCCESS`).

## 2. Thread-Pinning Investigation (Java Flight Recorder)

Method: a JFR `Recording` with the `jdk.VirtualThreadPinned` event enabled (threshold 10 ms) was started programmatically. 20 virtual-thread tasks each blocked (`Thread.sleep(50)`) inside the lock, and the recorded events were counted.

| Locking style | Pinned events (20 tasks) |
|---|---|
| `synchronized` + blocking call | **20** |
| `ReentrantLock` + blocking call | **0** |

Findings:
- Blocking inside a `synchronized` block pins the virtual thread to its carrier thread (Java 21), so the carrier cannot run other virtual threads during the block.
- `ReentrantLock` lets the virtual thread unmount while blocked, so there is no pinning.

Recommendation: in code that runs on the agent executor, avoid blocking calls (sleep, I/O, remote calls) inside `synchronized` blocks. Use `ReentrantLock` instead. Optional runtime check: `-Djdk.tracePinnedThreads=full`.

## 3. Memory and Resource Usage

Scenario: 10,000 concurrent virtual-thread tasks, each sleeping 1 second.

| Measurement | Value |
|---|---|
| Heap before | 8 MB |
| Heap during (10,000 tasks active) | 31 MB |
| Heap after tasks finished and GC | 12 MB |
| JVM platform threads during the run | 11 |

Findings:
- 10,000 concurrent tasks needed only 11 platform threads, so there is no thread-per-task OS thread cost.
- Heap grew by about 23 MB while 10,000 tasks were active (roughly 2 KB per task).
- After completion and GC, heap returned to 12 MB, about 4 MB above the starting value. This small difference is expected from class loading and JIT activity and is far below the 50 MB leak threshold used in the test. No memory leak was detected.

Limitations: heap is measured with `Runtime` (approximate), on a single run in a shared Codespace. Numbers vary between runs.

## 4. Conclusion

- The virtual-thread executor handles 10,000+ concurrent tasks correctly and quickly.
- Pinning occurs only with blocking inside `synchronized`, and is avoidable with `ReentrantLock`.
- No memory leak was found in the tested scenario.