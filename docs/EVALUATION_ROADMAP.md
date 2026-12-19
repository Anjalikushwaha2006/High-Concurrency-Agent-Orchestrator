# Evaluation Roadmap

How the orchestrator is evaluated for the Zaalima Development Pvt. Ltd. review: criteria, metrics, targets, evidence and the plan to close the gaps. The scores themselves are in `SCORING_MATRICES.md`.

> The criteria, weights and targets below were defined by the team for this project. If Zaalima provides its own rubric, keep the evidence and replace the weights in `SCORING_MATRICES.md`.

## 1. Approach

1. Four criteria groups: **performance, scalability, reliability, resource utilization**.
2. Each group has measurable criteria with a metric, a target and the test that produces the evidence.
3. Every criterion is scored 0-5 with one fixed rubric and weighted to a total of 100.
4. A score is only given for what a test or measurement shows. Anything not measured is marked and scored on what exists.
5. Evidence comes from the automated test suite (114 tests, CI) and the monitoring endpoints, so the evaluation can be repeated with `mvn clean test`.

### Scoring rubric (same for all criteria)

| Score | Meaning |
|---|---|
| 5 | implemented, measured by an automated test, meets the target with clear margin |
| 4 | implemented, measured, meets the target |
| 3 | implemented and tested functionally, but no measurement against a target, or a part is missing |
| 2 | partly implemented, or exists only in a limited form |
| 1 | designed or documented only |
| 0 | absent |

Bands for the total: 85-100 excellent, 70-84 good, 55-69 acceptable, below 55 needs work.

## 2. Criteria

### Performance (weight 30)

| ID | Criterion | Metric | Target | Evidence source |
|---|---|---|---|---|
| P1 | Throughput under concurrent requests | requests completed correctly out of requests sent | 1,000 concurrent requests, 0 failures, each served exactly once | `LoadBalancingIntegrationTest` scenario 1 |
| P2 | Latency visibility | average and maximum request time available at runtime; percentiles | avg/max exposed; p95/p99 exposed | `ExecutionMonitor`, `/api/monitoring/summary` |
| P3 | Task fan-out | agent tasks run concurrently within the time limit | 10,000 tasks of 2 s each inside the 30 s timeout | `AgentTaskService`, virtual-thread tests |

### Scalability (weight 25)

| ID | Criterion | Metric | Target | Evidence source |
|---|---|---|---|---|
| S1 | Concurrency model | platform threads and heap while 10,000 tasks run | tasks do not map to OS threads; heap stays small | `VirtualThread*Test` |
| S2 | Load distribution across nodes | share of requests per node | every node at least 10% of requests (fair share 25% with 4 nodes) | `LoadBalancingIntegrationTest` scenario 1 |
| S3 | Several orchestrator instances | state shared between instances | registry and utilization shared | design review (`ARCHITECTURE.md`) |

### Reliability (weight 30)

| ID | Criterion | Metric | Target | Evidence source |
|---|---|---|---|---|
| R1 | Node error handling | caller gets a defined error, node utilization returns to 0 | 503 for node error, node released | `LoadBalancingIntegrationTest` scenarios 2-4 |
| R2 | Retry, circuit breaker, failover | request still succeeds when one node fails | success via another node | resilience module (not merged) |
| R3 | Node liveness detection | time until a dead node stops being selected | at most 3 missed heartbeats (45 s) | heartbeat design |
| R4 | Mutual exclusion and data integrity | only one holder of a lock; safe release | no double lock, only the owner releases | `RedisLockService` tests |

### Resource utilization (weight 15)

| ID | Criterion | Metric | Target | Evidence source |
|---|---|---|---|---|
| U1 | Memory | heap before, during, after 10,000 tasks | well below 256 MB during, returns near baseline | Sumaya's memory test |
| U2 | Thread usage and pinning | platform threads; pinned events with the project's locking style | few threads; 0 pinning in our code | pinning test |
| U3 | Utilization observability | per-node running tasks and runtime meters | per node and total available live | `NodeUtilizationTracker`, Micrometer meters |

## 3. Measured results so far

| Measurement | Result | Source |
|---|---|---|
| Test suite | 114 tests, 0 failures, 0 errors, 0 skipped (Java 21.0.13.1, Redis running) | Week 3 final run |
| 1,000 concurrent requests, 4 nodes | all succeeded, 5,756 ms for the whole batch; per node 251 / 250 / 250 / 249 | `LoadBalancingIntegrationTest` |
| Heap with 10,000 virtual-thread tasks | 33 MB before, about 50-52 MB during, 36 MB after | virtual-thread tests |
| Platform threads in that run | 17 | virtual-thread tests |
| Pinning, `ReentrantLock` + sleep | 0 events | pinning test |
| Pinning, `synchronized` + sleep | 20 events (the pattern to avoid) | pinning test |

The 5,756 ms figure is for a test with fake nodes that simulate work, on a development machine. It shows correctness and fair distribution under concurrency. It is not a production throughput number.

## 4. Roadmap

| Phase | Work | Closes | Output |
|---|---|---|---|
| 1. Now | publish documents and scoring; merge PR #12 | documentation, S2, U3 | this folder |
| 2. Resilience | merge Heena's module; add failover scenario; add heartbeat-expiry sweep | R2, R3 | scores R2 and R3 rise |
| 3. Latency | add timer metrics with percentiles (p50/p95/p99) to the request filter | P2 | percentile targets can be scored |
| 4. Load test | repeatable load script (k6 or JMeter) against a running instance with real worker processes; ramp 100 -> 1,000 -> 5,000 concurrent requests | P1, P3 | throughput and latency table with dates |
| 5. Multi-instance | move registry and utilization to Redis; run two orchestrators behind a balancer | S3 | multi-instance test |
| 6. Final validation | full run on a clean checkout, scoring re-done, results added to the matrices | all | final report |

Each phase ends with `mvn clean test` green on CI and an update of the matrices (score, evidence, date).

## 5. How to repeat the evaluation

```bash
docker compose up -d
mvn clean test                                   # evidence for P1, S1, S2, R1, R4, U1, U2
mvn spring-boot:run &                            # then read live numbers:
curl -s localhost:8080/api/monitoring/summary    # P2, U3
```

Then update the Score and Evidence columns in `SCORING_MATRICES.md` and recompute the weighted total.
