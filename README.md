# High-Concurrency-Agent-Orchestrator

## 1. Project Overview

The High-Concurrency Agent Orchestrator is a Java-based backend application designed to manage and coordinate multiple autonomous agents efficiently. It focuses on concurrent processing, agent management, asynchronous communication, and scalable system architecture.

## 2. Technology Stack

- Java 21
- Spring Boot 4.1.2
- Maven
- REST APIs
- Java Virtual Threads
- Redis Pub/Sub
- Docker
- Git and GitHub
- Resilience4j (CircuitBreaker, Bulkhead, TimeLimiter)
- Spring Boot Actuator and Micrometer (monitoring)
- JUnit 5 and JFR (testing and pinning detection)

## 3. Project Objectives

- Manage and coordinate multiple autonomous agents.
- Handle multiple requests efficiently.
- Support concurrent execution.
- Enable communication between application components.
- Build a scalable and modular backend system.

## 4. Weekly Development Progress

### Week 1 – Project Setup and REST API Development

- Initial Spring Boot project setup.
- Java 21 and Maven configuration.
- Backend package and project structure creation.
- Agent registration REST API development.
- Agent management endpoints.
- API testing and GitHub integration.

### Week 2 – Concurrency and Messaging

- Java Virtual Threads implementation.
- Structured Concurrency development.
- Redis Pub/Sub messaging implementation.
- Distributed locking development.
- Component integration and testing.

### Week 3 – Load Balancing, Resilience, Virtual Thread Testing and Monitoring

- Dynamic least-utilized-node load balancing and payload routing.
- Resilience4j fault tolerance: CircuitBreaker, Bulkhead and TimeLimiter.
- Virtual thread safety tests: concurrent execution, shutdown, exception isolation and timeouts (6 tests).
- Thread pinning tests using JFR: `synchronized` produced pinned events, `ReentrantLock` produced none.
- Memory test: 10,000 virtual threads with about 11 platform threads and stable heap.
- Monitoring endpoints (`/api/monitoring/summary`, `/api/monitoring/nodes`) and Micrometer metrics under `/actuator/metrics`.
- Integration tests with 1,000 concurrent requests over real HTTP.
- Report: `docs/week3-virtual-thread-report.md`.

### Week 4 – Deployment, Benchmarking and Dashboard

- Multi-stage Dockerfile and Docker Compose for the orchestrator and Redis.
- Redis health checks and service dependency configuration.
- Virtual vs platform thread performance benchmark and report.
- Interactive terminal dashboard with live telemetry.
- Operational structure, evaluation roadmap and scoring matrices in `docs/`.

## 5. System Modules

- **Agent Management:** Handles agent registration and management.
- **REST API Layer:** Provides endpoints for backend communication.
- **Concurrency Management:** Supports concurrent operations using Java concurrency features.
- **Messaging System:** Uses Redis Pub/Sub for asynchronous event communication.
- **Distributed Coordination:** Supports coordination between multiple agents.
- **Resilience Layer:** Resilience4j CircuitBreaker, Bulkhead and TimeLimiter protect node calls.
- **Monitoring:** Actuator and Micrometer metrics plus monitoring REST endpoints.
- **Terminal Dashboard:** Interactive live view of orchestrator telemetry.

## 6. Project Structure

- `config` – Application configuration.
- `controller` – REST API controllers.
- `messaging` – Redis event publisher and subscriber.
- `model` – Data models.
- `OrchestratorApplication.java` – Main application entry point.

## 7. Setup and Execution

### Prerequisites

- Java 21
- Docker Desktop
- Git

### Start Redis

```bash
docker run -d --name redis-server -p 6379:6379 redis
```

### Run the Application

```powershell
.\mvnw.cmd spring-boot:run
```

## 8. Project Goal

To develop a high-performance and scalable autonomous agent orchestration system using modern Java technologies, concurrency mechanisms, and distributed communication.

## 9. Docker Compose Deployment (Week 4)

### Prerequisites

- Docker Desktop installed and running.
- Git installed.

### Configure Registration Key

Generate a temporary registration key in PowerShell:

```powershell
$env:ORCHESTRATOR_REGISTRATION_KEY = [guid]::NewGuid().ToString("N")
```

### Build and Start Services

```powershell
docker compose config
docker compose up -d --build
```

### Verify Deployment

Check the running containers:

```powershell
docker compose ps
```

Check orchestrator health:

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
```

Check Redis connectivity:

```powershell
docker compose exec redis redis-cli ping
```

Expected Redis response: `PONG`.

### View Logs

```powershell
docker compose logs
```

### Stop Services

```powershell
docker compose down
```

Docker Compose starts the Spring Boot orchestrator and Redis together. The orchestrator waits for Redis to become healthy before starting.

## 10. Docker Deployment Troubleshooting

### 1. Check Container Status

If the application does not start, check the container status:

```powershell
docker compose ps
```

### 2. Check Application Logs

To identify application startup errors:

```powershell
docker compose logs orchestrator
```

To check Redis logs:

```powershell
docker compose logs redis
```

### 3. Verify Application Health

Check whether the orchestrator is running:

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
```

The expected response should show:

```json
{
  "status": "UP"
}
```

### 4. Verify Redis Connectivity

Run:

```powershell
docker compose exec redis redis-cli ping
```

Expected response: `PONG`.

### 5. Restart the Deployment

To stop the containers:

```powershell
docker compose down
```

To rebuild and start the services:

```powershell
docker compose up -d --build
```

### 6. Registration Key Configuration

If the orchestrator fails because the registration key is missing, configure it in PowerShell before starting Docker Compose:

```powershell
$env:ORCHESTRATOR_REGISTRATION_KEY = [guid]::NewGuid().ToString("N")
docker compose up -d --build
```

## 11. Performance Benchmark: Virtual vs Platform Threads (Week 4)

Test: `ThreadModelBenchmarkTest`. Platform pool = 200 threads. IO-bound task = 100 ms sleep.

| Workload | Tasks | Virtual (ms) | Platform (ms) | Speed-up |
|---|---|---|---|---|
| IO-bound | 100 | 102 | 116 | 1.1x |
| IO-bound | 1,000 | 116 | 527 | 4.5x |
| IO-bound | 10,000 | 487 | 5,027 | 10.3x |
| CPU-bound | 1,000 | 6,408 | 6,293 | about equal |

Virtual threads handle 10,000 blocking tasks with about 12 JVM threads, while the platform pool needs 212. For CPU-bound work both are limited by CPU cores, so there is no gain.

Run the benchmark (Redis not required): `./mvnw -Dtest=ThreadModelBenchmarkTest test`

Full report: `docs/week4-performance-benchmark.md`

## 12. Terminal Dashboard (Week 4)

Interactive terminal dashboard showing live Virtual Thread counts, JVM carrier platform threads, heap memory usage, registered cluster agents, and Resilience4j circuit breaker and bulkhead health, with interactive burst and failure-probe controls.

Run (Windows PowerShell):

    .\mvnw.cmd spring-boot:run "-Dspring-boot.run.jvmArguments=--enable-preview" "-Dspring-boot.run.arguments=--orchestrator.dashboard.enabled=true" "-Dmaven.compiler.release=22"

Java note: the project targets Java 21 (`pom.xml`). This command was tested on JDK 22, where `-Dmaven.compiler.release=22` is needed because preview features only run on the same Java version they were compiled for. On JDK 21, omit the `-Dmaven.compiler.release=22` part. This was not tested on JDK 21.
