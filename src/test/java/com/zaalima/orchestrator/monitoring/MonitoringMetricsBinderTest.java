package com.zaalima.orchestrator.monitoring;

import com.zaalima.orchestrator.model.Agent;
import com.zaalima.orchestrator.service.AgentRegistryService;
import com.zaalima.orchestrator.service.NodeUtilizationTracker;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MonitoringMetricsBinderTest {

    @Test
    void publishesNodeAndRequestNumbersAsMeters() {
        AgentRegistryService registry = new AgentRegistryService();
        NodeUtilizationTracker tracker = new NodeUtilizationTracker();
        ExecutionMonitor monitor = new ExecutionMonitor();
        NodeMonitoringService nodes = new NodeMonitoringService(registry, tracker, monitor);

        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        new MonitoringMetricsBinder(nodes, monitor).bindTo(meters);

        Agent agent = new Agent("node-1", "node-1", "WORKER", null);
        agent.setEndpoint("http://localhost:7001");
        registry.register(agent);
        tracker.increment("node-1");
        tracker.increment("node-1");
        monitor.requestStarted();
        monitor.requestFinished(200, 4_000_000);
        monitor.requestStarted();
        monitor.requestFinished(503, 8_000_000);

        assertEquals(1.0, meters.get("orchestrator.nodes.total").gauge().value(), 0.0001);
        assertEquals(1.0, meters.get("orchestrator.nodes.active").gauge().value(), 0.0001);
        assertEquals(2.0, meters.get("orchestrator.tasks.inflight").gauge().value(), 0.0001);
        assertEquals(2.0, meters.get("orchestrator.requests.total").functionCounter().count(), 0.0001);
        assertEquals(1.0, meters.get("orchestrator.requests.failed").functionCounter().count(), 0.0001);
        assertEquals(8.0, meters.get("orchestrator.requests.max.ms").gauge().value(), 0.0001);
    }
}
