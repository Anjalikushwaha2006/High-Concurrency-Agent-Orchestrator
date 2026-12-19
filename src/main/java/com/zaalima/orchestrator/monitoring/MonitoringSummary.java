package com.zaalima.orchestrator.monitoring;

import java.time.Instant;
import java.util.List;

/** Everything the monitoring endpoint reports: node utilization and request execution. */
public record MonitoringSummary(
        Instant timestamp,
        int totalNodes,
        int activeNodes,
        int tasksInFlight,
        ExecutionStats requests,
        List<NodeStatus> nodes) {
}
