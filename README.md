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

### Week 3 – Dynamic Load Balancing

- Dynamic least-utilized-node load balancing.
- Task routing based on node utilization.
- Payload routing and handling.
- Load-balancing integration and unit testing.

### Week 4 – Docker Deployment

- Multi-stage Dockerfile configuration.
- Docker Compose setup for the Spring Boot application and Redis.
- Redis health checks and service dependency configuration.
- Container build and deployment verification.
- README deployment documentation.

## 5. System Modules

- **Agent Management:** Handles agent registration and management.
- **REST API Layer:** Provides endpoints for backend communication.
- **Concurrency Management:** Supports concurrent operations using Java concurrency features.
- **Messaging System:** Uses Redis Pub/Sub for asynchronous event communication.
- **Distributed Coordination:** Supports coordination between multiple agents.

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