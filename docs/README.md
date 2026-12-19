# Documentation Index

Single entry point for the project documentation. Keep this table up to date when a document is added or changes owner.

| Document | Content | Owner | Week | Status |
|---|---|---|---|---|
| [ARCHITECTURE.md](ARCHITECTURE.md) | final architecture, modules, flows, design decisions | Kavinayasri | 4 | final |
| [OPERATIONAL_STRUCTURE.md](OPERATIONAL_STRUCTURE.md) | components, configuration, start/stop, runbook, team workflow, limits | Kavinayasri | 4 | final |
| [EVALUATION_ROADMAP.md](EVALUATION_ROADMAP.md) | criteria, metrics, targets, rubric, measured results, roadmap | Kavinayasri | 4 | final |
| [SCORING_MATRICES.md](SCORING_MATRICES.md) | scored matrices, projection, module readiness, requirement coverage | Kavinayasri | 4 | final (re-score after each phase) |
| [WEEK3_INTEGRATION.md](WEEK3_INTEGRATION.md) | Week 3 integration, monitoring, test results | Kavinayasri | 3 | in PR #12 |
| [week3-virtual-thread-report.md](week3-virtual-thread-report.md) | safety, pinning and memory results for virtual threads | Sumaya | 3 | in PR #12 |
| [grpc/](grpc/) | gRPC registration guide | Kavinayasri | 1 | merged |
| [API_ENDPOINTS.md](API_ENDPOINTS.md) | REST endpoints generated from the controllers | generated | 4 | regenerate on API change |

Some of these files exist only after PR #12 and the Week 4 PR are merged. After PR #12 is merged, regenerate `API_ENDPOINTS.md`: it will then also list `/api/tasks/execute` and `/api/monitoring/*`.

## Reading order

1. `ARCHITECTURE.md`: what the system is.
2. `OPERATIONAL_STRUCTURE.md`: how to run and operate it.
3. `EVALUATION_ROADMAP.md`: how it is judged.
4. `SCORING_MATRICES.md`: the current scores.

## Final documentation checklist

- [ ] PR #12 (Week 3) merged
- [ ] Week 4 documents merged
- [ ] Resilience module merged, `WEEK3_INTEGRATION.md` open points updated
- [ ] Scores in `SCORING_MATRICES.md` re-done after the final test run
- [ ] Each member checked their rows (owner, status) in this index and in Matrix 4
- [ ] Root `README.md` points to this folder (it still says Spring Boot 3; the project uses 4.1.2)
