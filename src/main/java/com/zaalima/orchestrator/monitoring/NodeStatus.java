package com.zaalima.orchestrator.monitoring;

/** One worker node as seen by the monitor: who it is and how many tasks it is running right now. */
public record NodeStatus(String agentId, String status, String endpoint, int activeTasks) {
}
