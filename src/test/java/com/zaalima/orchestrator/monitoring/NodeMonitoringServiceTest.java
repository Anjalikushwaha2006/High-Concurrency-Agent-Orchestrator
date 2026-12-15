package com.zaalima.orchestrator.monitoring;

import com.zaalima.orchestrator.model.Agent;
import com.zaalima.orchestrator.service.AgentRegistryService;
import com.zaalima.orchestrator.service.NodeUtilizationTracker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NodeMonitoringServiceTest {

    private AgentRegistryService registry;
    private NodeUtilizationTracker tracker;
    private ExecutionMonitor executionMonitor;
    private NodeMonitoringService service;

    @BeforeEach
    void setUp() {
        registry = new AgentRegistryService();
        tracker = new NodeUtilizationTracker();
        executionMonitor = new ExecutionMonitor();
        service = new NodeMonitoringService(registry, tracker, executionMonitor);
    }

    private void registerNode(String id) {
        Agent agent = new Agent(id, id, "WORKER", null);
        agent.setEndpoint("http://localhost:7001");
        registry.register(agent);
    }

    @Test
    void emptyRegistryGivesAnEmptySummary() {
        MonitoringSummary summary = service.summary();

        assertEquals(0, summary.totalNodes());
        assertEquals(0, summary.activeNodes());
        assertEquals(0, summary.tasksInFlight());
        assertTrue(summary.nodes().isEmpty());
        assertEquals(0, summary.requests().total());
    }

    @Test
    void listsNodesSortedByIdWithTheirRunningTasks() {
        registerNode("node-b");
        registerNode("node-a");
        tracker.increment("node-b");
        tracker.increment("node-b");

        List<NodeStatus> nodes = service.nodes();

        assertEquals(2, nodes.size());
        assertEquals("node-a", nodes.get(0).agentId());
        assertEquals(0, nodes.get(0).activeTasks());
        assertEquals("node-b", nodes.get(1).agentId());
        assertEquals(2, nodes.get(1).activeTasks());
        assertEquals("http://localhost:7001", nodes.get(1).endpoint());
    }

    @Test
    void summaryAddsUpNodesTasksAndRequestStatistics() {
        registerNode("node-1");
        registerNode("node-2");
        tracker.increment("node-1");
        tracker.increment("node-2");
        tracker.increment("node-2");
        executionMonitor.requestStarted();
        executionMonitor.requestFinished(200, 2_000_000);

        MonitoringSummary summary = service.summary();

        assertEquals(2, summary.totalNodes());
        assertEquals(2, summary.activeNodes());
        assertEquals(3, summary.tasksInFlight());
        assertEquals(1, summary.requests().total());
        assertEquals(1, summary.requests().succeeded());
    }

    @Test
    void countersMatchTheSummary() {
        registerNode("node-1");
        registerNode("node-2");
        tracker.increment("node-1");

        assertEquals(2, service.totalNodeCount());
        assertEquals(2, service.activeNodeCount());
        assertEquals(1, service.tasksInFlight());
    }

    @Test
    void utilizationDropsBackWhenTasksFinish() {
        registerNode("node-1");
        tracker.increment("node-1");
        assertEquals(1, service.tasksInFlight());

        tracker.decrement("node-1");

        assertEquals(0, service.tasksInFlight());
    }
}
