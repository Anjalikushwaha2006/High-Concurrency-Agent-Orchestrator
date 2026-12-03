
package com.zaalima.orchestrator.service;

import org.springframework.stereotype.Service;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tracks the number of currently running tasks on each worker node.
 * Thread-safe for concurrent task updates.
 */
@Service
public class NodeUtilizationTracker {

    private final ConcurrentMap<String, AtomicInteger> utilization =
            new ConcurrentHashMap<>();

    /**
     * Increases the active task count for a node.
     */
    public int increment(String agentId) {
        validateAgentId(agentId);

        return utilization
                .computeIfAbsent(agentId, id -> new AtomicInteger(0))
                .incrementAndGet();
    }

    /**
     * Decreases the active task count after task completion.
     * The count never becomes negative.
     */
    public int decrement(String agentId) {
        validateAgentId(agentId);

        AtomicInteger count = utilization.get(agentId);

        if (count == null) {
            return 0;
        }

        return count.updateAndGet(current -> Math.max(0, current - 1));
    }

    /**
     * Returns the current active task count for a node.
     */
    public int getUtilization(String agentId) {
        validateAgentId(agentId);

        AtomicInteger count = utilization.get(agentId);

        return count == null ? 0 : count.get();
    }

    /**
     * Removes utilization information for a deregistered node.
     */
    public void remove(String agentId) {
        validateAgentId(agentId);
        utilization.remove(agentId);
    }

    private void validateAgentId(String agentId) {
        if (agentId == null || agentId.isBlank()) {
            throw new IllegalArgumentException(
                    "Agent ID cannot be null or blank"
            );
        }
    }
}