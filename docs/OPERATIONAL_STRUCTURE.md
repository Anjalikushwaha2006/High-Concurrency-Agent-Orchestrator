# Operational Structure

Final operational structure of the High-Concurrency Autonomous Agent Orchestrator (Spring Boot 4.1.2, Java 21).
Status: state after the Week 3 integration (PR #12; `main` gets load balancing, routing and monitoring when it is merged). See `ARCHITECTURE.md` for the design and `EVALUATION_ROADMAP.md` for how it is judged.

## 1. Runtime components

| Component | Port | Purpose | Required |
|---|---|---|---|
| Orchestrator (Spring Boot, Tomcat 11, virtual threads) | 8080 (default) | REST API, load balancing, payload routing, monitoring | yes |
| gRPC server (agent registration, heartbeat) | 9090 (`GRPC_SERVER_PORT`) | agents register and send heartbeats here | yes |
| Redis 7 | 6379 (`REDIS_HOST`, `REDIS_PORT`) | distributed lock and Pub/Sub event channel (`agent-events`) | yes (tests and lock/Pub-Sub features) |
| Worker nodes (agents) | any | execute routed tasks over HTTP (`POST <endpoint>/api/tasks/execute`) | at least one for task execution |

## 2. Configuration

| Property | Environment variable | Default | Meaning |
|---|---|---|---|
| `spring.threads.virtual.enabled` | – | `true` | request handling on virtual threads |
| `server.tomcat.max-connections` | – | `12000` | connection ceiling for high concurrency |
| `grpc.server.port` | `GRPC_SERVER_PORT` | `9090` | gRPC listener (`-1` disables it, used in integration tests) |
| `orchestrator.heartbeat-interval-seconds` | – | `15` | heartbeat interval expected from agents |
| `orchestrator.security.registration-key` | `ORCHESTRATOR_REGISTRATION_KEY` | empty | shared key checked by the gRPC auth interceptor |
| `spring.data.redis.host` / `port` | `REDIS_HOST` / `REDIS_PORT` | `localhost` / `6379` | Redis connection (timeout 2 s) |
| `app.redis.channel` | – | `agent-events` | Pub/Sub channel |
| `orchestrator.node-id` | `NODE_ID` | `node-1` | identity of this orchestrator instance (lock owner) |
| `management.endpoints.web.exposure.include` | – | `health,info,metrics` | exposed Actuator endpoints |

Set `ORCHESTRATOR_REGISTRATION_KEY` in every non-local environment. An empty key means registration is not protected.

## 3. Start, stop, verify

Prerequisites: **JDK 21** (the build uses a Java 21 preview feature and fails on newer JDKs), Maven, Docker.

```bash
docker compose up -d                 # Redis
mvn clean test                       # full test suite
mvn spring-boot:run                  # start the orchestrator
```

Verify after start:

| Check | Expected |
|---|---|
| `GET /actuator/health` | `UP` |
| `GET /api/monitoring/summary` | JSON with node counts, tasks in flight and request statistics |
| `GET /actuator/metrics/orchestrator.nodes.active` | number of ACTIVE nodes |

Stop with Ctrl+C or SIGTERM. Registered agents and utilization counters are in memory and are rebuilt when agents register again.

## 4. Operating the system

Agent life cycle: an agent registers (gRPC, or `POST /api/agents/register`) and becomes ACTIVE; it is selectable for routing only if its endpoint is `http://` or `https://`; it leaves by deregistering.

Request path: `POST /api/tasks/execute` -> monitoring filter -> routing controller -> load balancer (lowest utilization, reserved) -> worker node -> response; the node is always released.

Runbook:

| Symptom | Check | Action |
|---|---|---|
| Task requests return 503 | `/api/monitoring/nodes`: any ACTIVE node with an `http(s)` endpoint? | register a worker; check the worker's own health |
| 503 for one specific node | `serverErrors` in `/api/monitoring/summary`; worker logs | fix or deregister the worker (dead nodes are not removed automatically, see section 6) |
| 400 on task requests | request body | `taskId` is required |
| 502 on task requests | network path to worker | check endpoint reachability from the orchestrator |
| Lock endpoints fail or time out | Redis reachable? `REDIS_HOST` / `REDIS_PORT` | start or fix Redis; timeout is 2 s |
| gRPC registration rejected | registration key | client key must equal `ORCHESTRATOR_REGISTRATION_KEY` |
| Build fails with "invalid source release 21 with --enable-preview" | `mvn -v` | run Maven on JDK 21 (`JAVA_HOME`) |
| One node gets all tasks | `/api/monitoring/nodes`, running tasks per node | utilization is by running tasks, so slow nodes legitimately hold more; compare per-node counts after a load run |

## 5. Team structure and workflow

| Member | Area |
|---|---|
| Anjali | repository owner, REST API, Redis Pub/Sub, CI, load balancing, merges pull requests |
| Sumaya | structured concurrency, virtual-thread tests |
| Heena | virtual threads, resilience module (retry / circuit breaker / failover) |
| Kavinayasri | gRPC registration (Week 1), Redis lock (Week 2), integration, monitoring and validation (Week 3), operational structure and evaluation roadmap (Week 4) |

Rules the team follows:

1. One branch per member and task; no direct pushes to `main`.
2. Commits with meaningful messages (`feat(...)`, `test(...)`, `docs(...)`).
3. Every change goes through a pull request; CI (`java-ci.yml`, with a Redis service) must be green and the owner approves before merge.
4. Modules are tested alone before they are integrated, and integration tests run against the real application on a random port.
5. Documentation is part of the change and lives in `docs/`.

Definition of done for a module: unit tests pass, integration scenario exists, documented in `docs/`, CI green, reviewed.

## 6. Known operational limits

| Limit | Effect | Planned handling |
|---|---|---|
| Resilience module not merged | no retry, circuit breaker or failover; a failing node returns 503 to the caller | merge Heena's module, add a failover scenario |
| No heartbeat-expiry sweep | a dead node stays ACTIVE until it deregisters | expire nodes after missed heartbeats (3 x 15 s proposed) |
| Registry and utilization are in memory | each orchestrator instance has its own view; restart clears it | share state through Redis before running several instances |
| Routing delivers once, 10 s timeout | slow worker holds a request for up to 10 s | retry and timeout policy in the resilience module |
| Only `health,info,metrics` exposed | no Prometheus scrape endpoint | add `micrometer-registry-prometheus` and expose `prometheus` |
