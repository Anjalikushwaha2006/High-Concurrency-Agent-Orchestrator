
package com.zaalima.orchestrator.service;

import com.zaalima.orchestrator.model.Agent;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

@Service
public class NodeLoadBalancerService {

    private final AgentRegistryService registry;
    private final NodeUtilizationTracker utilizationTracker;

    public NodeLoadBalancerService(
            AgentRegistryService registry,
            NodeUtilizationTracker utilizationTracker) {

        this.registry = registry;
        this.utilizationTracker = utilizationTracker;
    }

    /**
     * Selects the active node with the lowest utilization
     * and reserves it for a task.
     */
    public synchronized Agent selectAndAcquireNode() {

        List<Agent> availableAgents = registry.all()
                .stream()
                .filter(agent ->
                        "ACTIVE".equalsIgnoreCase(agent.getStatus()))
                .filter(agent ->
                        agent.getEndpoint() != null
                                && !agent.getEndpoint().isBlank())
                // only HTTP(S) nodes can receive routed payloads (gRPC agents are skipped)
                .filter(agent -> agent.getEndpoint().startsWith("http://")
                        || agent.getEndpoint().startsWith("https://"))
                .toList();

        Agent selectedAgent = availableAgents.stream()
                .min(Comparator.comparingInt(agent ->
                        utilizationTracker.getUtilization(
                                agent.getAgentId())))
                .orElseThrow(() -> new IllegalStateException(
                        "No available agent nodes found"));

        utilizationTracker.increment(selectedAgent.getAgentId());

        return selectedAgent;
    }

    /**
     * Releases a node after its task completes or fails.
     */
    public void releaseNode(String agentId) {
        utilizationTracker.decrement(agentId);
    }

    /**
     * Returns the current utilization of a node.
     */
    public int getNodeUtilization(String agentId) {
        return utilizationTracker.getUtilization(agentId);
    }
}
