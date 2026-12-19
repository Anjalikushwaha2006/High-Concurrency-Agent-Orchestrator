# Week 3 – Integration, Monitoring and Validation

Branch: `integration-week3` (on top of `main` after the Week 2 integration, PR #9).

## 1. What was integrated

| Module | Owner | Branch | What it adds |
|---|---|---|---|
| Dynamic load balancing + payload routing | Anjali | `anjali-week3-load-balancing` | `NodeLoadBalancerService` (picks the ACTIVE node with the fewest running tasks), `NodeUtilizationTracker` (running tasks per node), `PayloadRoutingService`, `POST /api/tasks/execute` |
| Virtual-thread testing | Sumaya | `feature/virtual-thread-tests` | Safety, pinning, memory and executor tests, `docs/week3-virtual-thread-report.md` |
| Resilience (retry / circuit breaker / failover) | – | not available when this was written | **Pending.** See "Open points". |
| Monitoring, integration tests, documentation | Kavinayasri | `integration-week3` | `monitoring` package, `LoadBalancingIntegrationTest`, this document |

Both merged branches combined with `main` without conflicts.

### Integration steps

```bash
git checkout main && git pull origin main
git checkout -b integration-week3
git merge --no-ff origin/anjali-week3-load-balancing
git merge --no-ff origin/feature/virtual-thread-tests
# then the monitoring, tests and docs of this branch
```

Run everything with **Java 21** (Sumaya's code uses a preview feature that only compiles on JDK 21) and with Redis running:

```bash
docker compose up -d
mvn clean test
```

## 2. How a request flows

```
HTTP client
  -> TaskRequestMonitoringFilter      (counts the request, measures time and concurrency)
  -> TaskRoutingController            POST /api/tasks/execute
  -> PayloadRoutingService.routeTask  (validates the task id)
  -> NodeLoadBalancerService          (picks the ACTIVE HTTP node with the lowest utilization, reserves it)
  -> worker node                      POST <node endpoint>/api/tasks/execute
  <- response; the node is released in a finally block, so utilization always goes back down
```

Error mapping of the controller: missing task id -> 400, no usable node or node error -> 503, I/O failure -> 502.

## 3. Monitoring

### Endpoints

| Endpoint | Returns |
|---|---|
| `GET /api/monitoring/summary` | node counts, tasks in flight, request statistics and every node with its running tasks |
| `GET /api/monitoring/nodes` | only the nodes and how many tasks each is running |
| `GET /actuator/metrics/<name>` | the Micrometer meters below |

Request statistics (`requests`): `total`, `succeeded` (2xx/3xx), `clientErrors` (4xx), `serverErrors` (5xx), `inFlight`, `peakInFlight`, `averageMillis`, `maxMillis`. They cover calls to `/api/tasks/**`.

### Micrometer meters

| Meter | Meaning |
|---|---|
| `orchestrator.nodes.total` | registered nodes |
| `orchestrator.nodes.active` | nodes with status ACTIVE |
| `orchestrator.tasks.inflight` | tasks running on all nodes right now |
| `orchestrator.requests.total` | task requests received |
| `orchestrator.requests.failed` | task requests answered with 4xx / 5xx |
| `orchestrator.requests.max.ms` | slowest task request so far |

### Design notes

* The counters use `LongAdder` and atomics. They are lock-free, so thousands of virtual threads can report at once and nothing pins a carrier thread (see the pinning results in `docs/week3-virtual-thread-report.md`).
* Monitoring only reads. It is a servlet filter plus read-only services, so it does not change the load balancer or the router.

## 4. Tests

| Test class | Kind | What it proves |
|---|---|---|
| `ExecutionMonitorTest` | unit | status classification, in-flight and peak, average/max duration, exact totals with 5,000 virtual threads |
| `NodeMonitoringServiceTest` | unit | nodes sorted by id, running tasks per node, summary totals |
| `MonitoringMetricsBinderTest` | unit | the Micrometer meters show the right values |
| `LoadBalancingIntegrationTest` | integration | the real application on a random port with fake worker nodes, over real HTTP (see below) |
| `NodeLoadBalancerServiceTest`, `PayloadRoutingServiceTest` | unit (Anjali) | selection and routing logic |
| `VirtualThread*Test` | unit (Sumaya) | executor safety, pinning, memory with 10,000 tasks |

`LoadBalancingIntegrationTest` scenarios:

1. **1,000 concurrent requests over 4 nodes**: every request succeeds and is served exactly once, every node gets a real share (at least 10%, fair share is 25%), nodes really run tasks in parallel, utilization returns to 0 on every node, and the monitor and `/api/monitoring/summary` report the right numbers.
2. **A failing node** (HTTP 500) gives 503 to the caller, and the node is still released.
3. **No node available** gives 503.
4. **Bad payload** (no task id) gives 400 and never reaches a node.
5. **gRPC-only agents are never chosen** for payload routing.
6. **A node that deregisters** is no longer used.

## 5. Integration finding (fixed in this branch)

`EndpointValidator` accepts `http`, `https`, `grpc` and `grpcs` endpoints, and agents that register over gRPC have no HTTP endpoint. `NodeLoadBalancerService` chose any ACTIVE agent, but `PayloadRoutingService` can only deliver to `http://` and `https://` endpoints. A gRPC agent with the lowest utilization would be selected and the task would fail with 503.

Fix: `NodeLoadBalancerService` now only considers agents whose endpoint starts with `http://` or `https://` (2 lines). The existing tests are unaffected, and scenario 5 above covers it.

## 6. Results

### Baseline after merging the two teammate branches (Java 21.0.13.1, Redis running)

`Tests run: 95, Failures: 0, Errors: 0, Skipped: 0` – BUILD SUCCESS.

Numbers from Sumaya's tests in that run:

| Measurement | Result |
|---|---|
| Heap with 10,000 concurrent virtual-thread tasks | 33 MB before, 50 MB during, 36 MB after GC |
| Platform threads during that run | 17 |
| Pinning with `ReentrantLock` + sleep | 0 pinned events |
| Pinning with `synchronized` + sleep | 20 pinned events |

The pinning numbers confirm the rule to avoid blocking calls inside `synchronized` blocks on virtual threads. `NodeLoadBalancerService.selectAndAcquireNode()` is `synchronized`, but it only does in-memory work and no I/O, so it is not affected.

## 7. Open points

* **Resilience module is missing.** Retry, circuit breaker and failover are not part of this branch yet. When it is available it plugs into `PayloadRoutingService` / `NodeLoadBalancerService`, and a failover scenario can be added next to the "failing node" scenario.
* **A dead node stays ACTIVE.** There is no heartbeat-expiry sweep, so a node that stops answering is still selected until it deregisters. This is the natural job of the resilience module.
* **`PayloadRoutingService` delivers once, with a 10 s timeout and no retry.**

### Final run on integration-week3 (Java 21, Redis running)

`Tests run: 114, Failures: 0, Errors: 0, Skipped: 0` – BUILD SUCCESS.

INTEGRATION REPORT: 1000 concurrent requests over 4 nodes took 5756 ms, served per node = {it-node-3=251, it-node-4=250, it-node-1=250, it-node-2=249}
