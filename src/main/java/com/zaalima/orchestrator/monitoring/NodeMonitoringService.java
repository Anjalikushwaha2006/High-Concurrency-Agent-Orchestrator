package com.zaalima.orchestrator.monitoring;

import com.zaalima.orchestrator.model.Agent;
import com.zaalima.orchestrator.service.AgentRegistryService;
import com.zaalima.orchestrator.service.NodeUtilizationTracker;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * Combines the three sources of truth into one view: the registry (which nodes exist),
 * the utilization tracker (how busy each one is) and the execution monitor (request counters).
 * It only reads; it never changes routing.
 */
@Service
public class NodeMonitoringService {

    private final AgentRegistryService registry;
    private final NodeUtilizationTracker utilizationTracker;
    private final ExecutionMonitor executionMonitor;

    public NodeMonitoringService(AgentRegistryService registry,
                                 NodeUtilizationTracker utilizationTracker,
                                 ExecutionMonitor executionMonitor) {
        this.registry = registry;
        this.utilizationTracker = utilizationTracker;
        this.executionMonitor = executionMonitor;
    }

    /** All registered nodes with their running-task count, sorted by id. */
    public List<NodeStatus> nodes() {
        return registry.all().stream()
                .map(agent -> new NodeStatus(
                        agent.getAgentId(),
                        agent.getStatus(),
                        agent.getEndpoint(),
                        utilizationTracker.getUtilization(agent.getAgentId())))
                .sorted(Comparator.comparing(NodeStatus::agentId))
                .toList();
    }

    public int totalNodeCount() {
        return registry.all().size();
    }

    public int activeNodeCount() {
        return (int) registry.all().stream().filter(NodeMonitoringService::isActive).count();
    }

    /** Tasks currently running across all registered nodes. */
    public int tasksInFlight() {
        return registry.all().stream()
                .mapToInt(agent -> utilizationTracker.getUtilization(agent.getAgentId()))
                .sum();
    }

    public MonitoringSummary summary() {
        List<NodeStatus> nodes = nodes();
        int active = (int) nodes.stream().filter(n -> "ACTIVE".equalsIgnoreCase(n.status())).count();
        int inFlight = nodes.stream().mapToInt(NodeStatus::activeTasks).sum();
        return new MonitoringSummary(Instant.now(), nodes.size(), active, inFlight,
                executionMonitor.snapshot(), nodes);
    }

    private static boolean isActive(Agent agent) {
        return "ACTIVE".equalsIgnoreCase(agent.getStatus());
    }
}
