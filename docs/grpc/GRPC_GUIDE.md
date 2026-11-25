# gRPC for Agent Registration (Member 4)

Project 1, High-Concurrency Autonomous Agent Orchestrator. Week 1 task: understand gRPC, design the registration interface, explore how it connects to the orchestrator.

---

## 1. gRPC from scratch

**RPC** (Remote Procedure Call) means calling a function that lives on another machine as if it were local:

```java
RegisterResponse r = client.register("analytics-agent", "http://host:7001", List.of("analytics"));
```

**gRPC** is Google's open-source RPC framework. Two ideas make it different from a typical REST/JSON API:

1. **Protocol Buffers (protobuf)**: data is sent as compact binary, not text JSON. Smaller and faster to parse.
2. **HTTP/2**: many calls share one connection, and streaming in both directions is built in.

It is **contract-first**: you write the interface once in a `.proto` file, and the compiler generates Java code for both server and client. The two sides cannot drift apart.

| | REST + JSON | gRPC + protobuf |
|---|---|---|
| Contract | Optional (OpenAPI) | Mandatory (`.proto`) |
| Payload | Text JSON | Binary |
| Transport | HTTP/1.1 usually | HTTP/2 |
| Streaming | Awkward | Built in |
| Browser-friendly | Yes | Not directly |
| Best for | Public APIs | Service-to-service calls |

**Why gRPC for agents?** Agents are internal services that call the orchestrator constantly (heartbeats). Small binary messages, one reused HTTP/2 connection per agent, and a strict contract suit that traffic. REST is kept too, for curl/browser/debugging.

### The four kinds of gRPC call
1. **Unary**: one request, one response. **This is all registration needs.**
2. **Server streaming**: one request, a stream of responses (e.g. live cluster load, possible later).
3. **Client streaming**: a stream of requests, one response.
4. **Bidirectional streaming**: both sides stream.

### Protobuf rules worth knowing
- Each field has a **number** (`string name = 1;`). The number identifies the field on the wire.
- **Never change or reuse a number** once released. Add new fields with new numbers.
- `repeated` means a list. `google.protobuf.Timestamp` is the standard time type.

### Status codes (gRPC's version of HTTP 404/400/401)
| Code | Used here when |
|---|---|
| `OK` | Success |
| `INVALID_ARGUMENT` | Register called with blank name/endpoint |
| `NOT_FOUND` | Heartbeat for an unknown agent id |
| `UNAUTHENTICATED` | Missing or wrong `x-registration-key` |

---

## 2. The interface I designed (`src/main/proto/agent_registry.proto`)

| RPC | Purpose | Notes |
|---|---|---|
| `Register` | Agent joins, gets an `agent_id` and heartbeat interval | Validates input |
| `Heartbeat` | "I'm alive", sent every N seconds | `NOT_FOUND` tells the agent to re-register |
| `Deregister` | Graceful leave | Idempotent: unknown id returns `removed=false`, not an error |
| `ListAgents` | Read-only list of live agents | For dashboard (Week 4) and load balancer (Week 3) |

Design decisions to mention in review:
- **Unary RPCs** are simple, easy to test and retry.
- **Server tells the agent its heartbeat interval**, so the orchestrator can change it without redeploying agents.
- **Secure registration**: every call needs an `x-registration-key` metadata header (the gRPC equivalent of an HTTP header), checked in constant time.
- **Deadlines**: the client sets a 5s deadline on every call so nothing hangs forever.
- **Versioned package** (`orchestrator.v1`) so a breaking change can become `v2` without breaking old agents.

---

## 3. How gRPC connects to the orchestrator

```
 Agent (client)                          Orchestrator (Spring Boot 3, Java 21)
 ┌──────────────────┐   gRPC :9090      ┌──────────────────────────────────────────────┐
 │ AgentRegistry    │ ───────────────►  │ GrpcSecurityConfig (checks x-registration-key)│
 │ Client           │  HTTP/2 + protobuf│            │                                  │
 └──────────────────┘                   │            ▼                                  │
                                        │ AgentRegistryGrpcService  (proto <-> domain)  │
 curl / browser ── REST :8080 ────────► │ AgentController           (JSON  <-> domain)  │
                                        │            │                                  │
                                        │            ▼                                  │
                                        │ AgentRegistryService (one shared registry)    │
                                        └──────────────────────────────────────────────┘
```

- **Both front doors share one `AgentRegistryService`.** An agent registered over gRPC shows up in the REST list and vice versa. The gRPC class only translates messages and delegates.
- **Virtual threads**: `VirtualThreadGrpcConfig` gives the gRPC server a virtual-thread-per-task executor, so thousands of concurrent agent calls don't exhaust OS threads (the project's core goal).
- **Auth** runs as a server interceptor, before any service code.
- **Later weeks**: Week 2 swaps the in-memory registry for Redis (cluster-wide state) and gRPC keeps working unchanged. Week 3's load balancer reads the registry (`ListAgents`) to pick the least-utilised node.

---

## 4. Files that are mine (Member 4)

```
src/main/proto/agent_registry.proto
src/main/java/com/zaalima/orchestrator/grpc/AgentRegistryGrpcService.java
src/main/java/com/zaalima/orchestrator/grpc/client/AgentRegistryClient.java
src/main/java/com/zaalima/orchestrator/grpc/client/DemoAgent.java
src/main/java/com/zaalima/orchestrator/config/GrpcSecurityConfig.java
src/main/java/com/zaalima/orchestrator/config/VirtualThreadGrpcConfig.java
src/test/java/com/zaalima/orchestrator/AgentRegistryGrpcTest.java
docs/grpc/GRPC_GUIDE.md
```
The gRPC dependencies and protobuf plugin in `pom.xml` are also needed. If teammates already have a `pom.xml`, merge only the gRPC parts.

---

## 5. Run and demo

```bash
export ORCHESTRATOR_REGISTRATION_KEY=my-secret
mvn spring-boot:run                       # gRPC on :9090, REST on :8080
```
In a second terminal (needs `grpcurl`):
```bash
grpcurl -plaintext -H 'x-registration-key: my-secret' \
  -d '{"name":"demo","endpoint":"http://localhost:7001","capabilities":["analytics"]}' \
  -import-path src/main/proto -proto agent_registry.proto \
  localhost:9090 orchestrator.v1.AgentRegistry/Register
```
Or run `DemoAgent` from your IDE: it registers, sends heartbeats, and deregisters on Ctrl+C. Run tests with `mvn verify`.

---

## 6. Known limits (say these honestly in review)
- Plaintext channel: production should use TLS, ideally **mTLS** so each agent has its own identity.
- One shared key for all agents (no per-agent credentials yet).
- Registry is in-memory, and there is no heartbeat-expiry sweep yet (Week 2/3).
- Unary only; streaming is a possible extension.

## 7. Likely review questions
- **Why gRPC over REST here?** Internal high-frequency traffic: binary, HTTP/2 multiplexing, strict contract, streaming.
- **What is a `.proto` file?** The interface contract; code for client and server is generated from it.
- **Why never reuse field numbers?** The number is the field's identity on the wire; reuse corrupts old clients.
- **How does it relate to virtual threads?** The gRPC executor is virtual-thread-per-task, so blocking work doesn't tie up OS threads.
- **What is metadata?** gRPC's headers; used here for the registration key.
- **What is a deadline?** A max time for a call; protects against hung connections.

---

## Configuration and security (added after PR review)

| Setting | Environment variable | Default | Meaning |
|---|---|---|---|
| `grpc.server.port` | `GRPC_SERVER_PORT` | `9090` | gRPC port. `-1` disables the gRPC server, `0` picks a free port. |
| `orchestrator.heartbeat-interval-seconds` | – | `15` | Seconds between heartbeats; sent to agents when they register. Must be > 0. |
| `orchestrator.security.registration-key` | `ORCHESTRATOR_REGISTRATION_KEY` | *(none)* | Shared secret agents send in the `x-registration-key` header. |

**There is no default key.** If the gRPC server is enabled and `ORCHESTRATOR_REGISTRATION_KEY` is empty, the application refuses to start. Never commit a key to the repository.

```bash
export ORCHESTRATOR_REGISTRATION_KEY='choose-a-long-random-value'
mvn spring-boot:run
# in a second terminal:
export ORCHESTRATOR_REGISTRATION_KEY='choose-a-long-random-value'
mvn -q exec:java -Dexec.mainClass=com.zaalima.orchestrator.grpc.client.DemoAgent
```

### One shared agent registry
REST (`/api/agents`) and gRPC both use `AgentRegistryService`, so an agent registered over one is visible over the other. `SharedRegistryTest` proves it.

### Validation rules
* Agent name: 1–100 characters.
* Endpoint: a URL with scheme `http`, `https`, `grpc` or `grpcs` and a host, at most 2048 characters (`EndpointValidator`).
* Agent id for heartbeat/deregister: non-blank, at most 128 characters.
* Errors: `INVALID_ARGUMENT` (bad input), `NOT_FOUND` (unknown agent on heartbeat), `UNAUTHENTICATED` (missing/wrong key).

### Integration notes
* Any `@SpringBootTest` should set `grpc.server.port=-1` (or provide the env var) so tests do not open a port.
* Two nodes on the same machine need different `GRPC_SERVER_PORT` values.

### Registry rules (second review round)
* **Validation lives in `AgentRegistryService.register(...)`**, so REST and gRPC follow the same rules. For REST this means `endpoint` is now **required** (a valid URL) as well as `agentName`; invalid input gives **HTTP 400**.
* **Duplicate ids are rejected**, never overwritten: REST gives **HTTP 409**, gRPC `ALREADY_EXISTS` (gRPC ids are generated, so this only happens for REST ids you choose yourself). An id becomes free again after deregistering.
* **The registry only hands out copies** (`find`, `all`, `snapshot`, `heartbeat`, and the REST response), so a caller can never change a stored agent. `Agent.getCapabilities()` is an unmodifiable set.
* `DemoAgent` checks `heartbeat.isAlive()` after waiting 3 seconds and prints a warning if the thread did not stop, before deregistering and closing the client.
