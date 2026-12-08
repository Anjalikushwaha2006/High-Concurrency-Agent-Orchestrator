# Scoring Matrices

Evaluation scoring for the orchestrator, using the criteria, rubric and targets from `EVALUATION_ROADMAP.md`.
Scale 0-5 per criterion; weighted score = weight x score / 5. Date of scoring: 2026-12-08, state of `main` plus PR #12 (114 tests passing).

## Matrix 1: criteria scores

| ID | Criterion | Weight | Score (0-5) | Weighted | Evidence | Why this score |
|---|---|---|---|---|---|---|
| P1 | Throughput under concurrent requests | 10 | 4 | 8.0 | 1,000 concurrent requests, all succeeded, each served once (5,756 ms) | target met; no repeatable benchmark against a real deployment yet |
| P2 | Latency visibility | 10 | 3 | 6.0 | average and maximum in `/api/monitoring/summary` | no p95/p99 yet |
| P3 | Task fan-out | 10 | 4 | 8.0 | 10,000 virtual-thread tasks complete; `AgentTaskService` limit 10,000, 30 s timeout | target met in tests; not yet run against real worker processes |
| S1 | Concurrency model | 10 | 5 | 10.0 | 17 platform threads and about 50 MB heap with 10,000 tasks | clearly beats the target, runs in CI |
| S2 | Load distribution across nodes | 10 | 4 | 8.0 | 251 / 250 / 250 / 249 over 4 nodes | even; tested with 4 nodes only |
| S3 | Several orchestrator instances | 5 | 2 | 2.0 | Redis lock and Pub/Sub exist | registry and utilization are in memory |
| R1 | Node error handling | 8 | 3 | 4.8 | failing node gives 503 and is released; bad payload 400; no node 503 | correct handling, but the caller still sees the failure |
| R2 | Retry, circuit breaker, failover | 10 | 0 | 0.0 | module not merged | absent from `main` |
| R3 | Node liveness detection | 6 | 2 | 2.4 | heartbeat interval 15 s defined | no expiry sweep; dead node stays ACTIVE |
| R4 | Mutual exclusion and data integrity | 6 | 4 | 4.8 | Redis lock tests (`SET NX PX`, Lua release) | tested; single Redis, no failover of Redis itself |
| U1 | Memory | 5 | 5 | 5.0 | 33 MB before, about 50 MB during, 36 MB after | far under target |
| U2 | Thread usage and pinning | 5 | 5 | 5.0 | 17 platform threads; 0 pinned events with `ReentrantLock` | meets target |
| U3 | Utilization observability | 5 | 4 | 4.0 | per-node running tasks, 6 Micrometer meters | no dashboard or Prometheus endpoint yet |
| | **Total** | **100** | | **68.0** | | |

## Matrix 2: score by criteria group

| Group | Weight | Score | % of group | Reading |
|---|---|---|---|---|
| Performance | 30 | 22.0 | 73% | solid; needs percentiles and a real load test |
| Scalability | 25 | 20.0 | 80% | strong on one instance; multi-instance open |
| Reliability | 30 | 12.0 | 40% | weakest group; resilience module and liveness sweep missing |
| Resource utilization | 15 | 14.0 | 93% | very good |
| **Total** | **100** | **68.0** | 68% | band: **acceptable** (55-69) |

## Matrix 3: projected score after the planned work

| Step | Change | New total |
|---|---|---|
| Today | as above | 68.0 |
| Resilience merged with a failover test | R2 0 -> 4 | 76.0 |
| Heartbeat-expiry sweep with a test | R3 2 -> 4 | 78.4 |
| Percentile timers | P2 3 -> 4 | 80.4 |
| Multi-instance state in Redis | S3 2 -> 4 | 82.4 |
| Real load test run and recorded | P1 4 -> 5, P3 4 -> 5 | 86.4 |

The projection is a plan, not a result. Scores only change when the test or measurement exists.

## Matrix 4: module readiness

| Module | Owner | Unit tests | Integration test | Documented | In `main` | Status |
|---|---|---|---|---|---|---|
| gRPC registration | Kavinayasri | yes | yes (lifecycle, error codes) | `docs/grpc` | yes | complete |
| Redis lock | Kavinayasri | yes | yes (needs Redis) | yes | yes | complete |
| Pub/Sub events | Anjali | yes | yes (needs Redis) | to verify | yes | complete |
| Structured concurrency, virtual threads | Sumaya, Heena | yes | yes | `week3-virtual-thread-report.md` | partly (tests and report in PR #12) | complete after PR #12 |
| Load balancing and routing | Anjali | yes | yes (1,000 requests) | yes | PR #12 | review |
| Monitoring | Kavinayasri | yes (13) | yes | `WEEK3_INTEGRATION.md` | PR #12 | review |
| Resilience | Heena | not available | not available | – | no | **missing** |
| Evaluation and operations docs | Kavinayasri | – | – | this folder | this PR | review |

## Matrix 5: requirement coverage (Weeks 1-4)

| Week | Requirement | Evidence | Covered |
|---|---|---|---|
| 1 | gRPC agent registration with authentication | gRPC service, interceptor, tests | yes |
| 2 | Redis distributed lock | `RedisLockService`, tests | yes |
| 2 | Redis Pub/Sub for agent events | messaging classes, tests | yes |
| 3 | Dynamic load balancing | `NodeLoadBalancerService`, scenario 1 | yes |
| 3 | Virtual-thread validation | memory, pinning, executor tests | yes |
| 3 | Resilience (retry, circuit breaker, failover) | – | **no** |
| 3 | Monitoring of node utilization and requests | monitoring package, endpoints, meters | yes |
| 3 | Concurrent-request validation | 1,000-request integration test | yes |
| 4 | Final operational structure | `OPERATIONAL_STRUCTURE.md` | yes |
| 4 | Scoring matrices | this file | yes |
| 4 | Evaluation criteria | `EVALUATION_ROADMAP.md` | yes |
| 4 | Final architecture and evaluation approach | `ARCHITECTURE.md`, `EVALUATION_ROADMAP.md` | yes |
| 4 | Coordinate final documentation | `README.md` index in this folder | yes |

## How to update

1. Re-run `mvn clean test` (Java 21, Redis up) and note the numbers.
2. Change Score, Evidence and Why for the criteria that moved.
3. Recompute Weighted (= weight x score / 5) and the totals in Matrix 1 and 2.
4. Add a dated row to Matrix 3 with the real result.
