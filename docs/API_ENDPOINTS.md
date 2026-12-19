# REST Endpoints

Generated from the controllers in `src/main/java` by `docs/gen-endpoints.py`. Regenerate after an API change:

```bash
python3 docs/gen-endpoints.py . > docs/API_ENDPOINTS.md
```

| Method | Path | Controller |
|---|---|---|
| GET | `/api/agents` | AgentController |
| POST | `/api/agents/register` | AgentController |
| POST | `/api/events/publish` | AgentEventController |
| POST | `/api/tasks/{taskId}/process` | TaskLockController |
| GET | `/ping` | PingController |

Actuator endpoints (`/actuator/health`, `/actuator/info`, `/actuator/metrics`) are exposed in addition. gRPC services are described in `grpc/`.

