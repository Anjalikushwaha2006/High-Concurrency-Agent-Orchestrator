# Final Architecture

High-Concurrency Autonomous Agent Orchestrator: Spring Boot 4.1.2, Java 21, virtual threads, gRPC, Redis.

## 1. Purpose

The orchestrator keeps a registry of agent nodes, receives task requests over REST, sends each task to the least-loaded active node, and reports what happens. It must handle thousands of concurrent requests without a thread per request.

## 2. Layers

```
                 +---------------------------------------------+
  REST clients ->|  REST layer (controllers)                   |
                 |  agents, tasks, locks, events, monitoring   |
                 +--------------------+------------------------+
                                      |
   +----------------------------------v------------------------------------+
   |  Service layer                                                        |
   |  AgentRegistryService   NodeLoadBalancerService   PayloadRoutingService|
   |  AgentTaskService       NodeUtilizationTracker    RedisLockService     |
   |  ExecutionMonitor / NodeMonitoringService (read-only monitoring)       |
   +-----+---------------------+---------------------+---------------------+
         |                     |                     |
   +-----v------+       +------v-------+      +------v--------+
   | gRPC server|       | HTTP client  |      | Redis         |
   | register / |       | to worker    |      | lock, Pub/Sub |
   | heartbeat  |       | nodes        |      |               |
   +-----+------+       +------+-------+      +---------------+
         ^                     |
   agents (gRPC)         worker nodes (HTTP)
```

Cross-cutting: virtual-thread executor (`VirtualThreadConfig`, `StructuredTaskRunner`), registration-key interceptor (gRPC), Actuator and Micrometer.

## 3. Modules

| Module | Main classes | Week | Responsibility |
|---|---|---|---|
| Agent registration | `AgentRegistryGrpcService`, `AgentRegistryClient`, auth interceptor, `EndpointValidator`, `AgentRegistryService`, `AgentController` | 1 | agents register, heartbeat, deregister; endpoints validated (`http`, `https`, `grpc`, `grpcs`) |
| Redis lock | `RedisLockService`, `TaskLockController` | 2 | `SET NX PX` acquire, Lua script release so only the owner unlocks |
| Pub/Sub events | messaging publisher and subscriber, `AgentEventController` | 2 | agent events on channel `agent-events` |
| Virtual threads and structured concurrency | `VirtualThreadConfig`, `StructuredTaskRunner`, `AgentTaskService` | 1-3 | run up to 10,000 tasks concurrently on virtual threads; 30 s timeout |
| Load balancing and routing | `NodeLoadBalancerService`, `NodeUtilizationTracker`, `PayloadRoutingService`, `TaskRoutingController` | 3 | pick lowest-utilization ACTIVE HTTP node, reserve it, forward the task, release in `finally` |
| Monitoring | `ExecutionMonitor`, `NodeMonitoringService`, `TaskRequestMonitoringFilter`, `MonitoringController`, `MonitoringMetricsBinder` | 3 | request statistics, per-node utilization, Micrometer meters |
| Resilience | retry, circuit breaker, failover | 3 | **not merged yet** |

## 4. Key flows

**Registration.** Agent calls gRPC `Register` with the registration key -> interceptor checks the key -> endpoint validated -> agent stored as ACTIVE -> event published -> agent sends heartbeats every 15 s -> agent deregisters.

**Task execution.** `POST /api/tasks/execute` -> monitoring filter starts timing -> controller validates `taskId` (400 if missing) -> `NodeLoadBalancerService.selectAndAcquireNode()` (synchronized, memory only) picks the ACTIVE `http(s)` agent with the fewest running tasks and increments its counter -> `PayloadRoutingService` posts to the node (10 s timeout) -> response returned -> counter decremented in `finally` -> filter records status and duration. No node: 503. Node error: 503. I/O failure: 502.

**Locking.** A caller asks for a lock on a resource -> Redis `SET key owner NX PX ttl` -> owner runs -> release with a Lua script that deletes the key only if the value still equals the owner.

## 5. Design decisions

| Decision | Reason |
|---|---|
| Virtual threads for request handling and tasks | blocking I/O (HTTP to nodes, Redis) does not cost an OS thread; 10,000 tasks ran on 17 platform threads |
| Lock-free counters in monitoring (`LongAdder`, atomics) | many threads report at the same time without blocking or pinning |
| `ReentrantLock`, not `synchronized`, around blocking code | `synchronized` plus sleep pinned the carrier thread (20 events) while `ReentrantLock` did not (0) |
| Load balancing by running tasks per node | simple, no extra state beyond the tracker; slow nodes naturally get fewer new tasks |
| Only `http(s)` agents are routable | the router speaks HTTP; found and fixed during Week 3 integration |
| Release in `finally` | utilization cannot leak when a node fails |
| gRPC for registration, HTTP for task payloads | typed contract and auth interceptor for control traffic; plain HTTP workers are easy to build |
| Redis for locks and events | atomic operations and a shared channel between instances |
| Monitoring is read-only | it cannot change routing behaviour |

## 6. Known gaps (and where they are handled)

| Gap | Handling |
|---|---|
| no retry, circuit breaker or failover | resilience module, then a failover test (roadmap phase 2) |
| dead nodes stay ACTIVE | heartbeat-expiry sweep (roadmap phase 2) |
| registry and utilization in memory | move to Redis for multi-instance (roadmap phase 5) |
| latency has average and maximum only | timers with percentiles (roadmap phase 3) |

## 7. Quality gates

* Unit tests per module; integration test with the real application, fake worker nodes and 1,000 concurrent requests.
* 114 tests on JDK 21 with Redis; CI runs them with a Redis service.
* Pull request review by the repository owner before merge.
