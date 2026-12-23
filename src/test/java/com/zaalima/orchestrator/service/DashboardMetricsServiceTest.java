package com.zaalima.orchestrator.service;

import com.zaalima.orchestrator.model.Agent;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DashboardMetricsServiceTest {

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    @Test
    void capturesLiveTelemetryAndRendersTerminalFrame() {
        AgentRegistryService registry = new AgentRegistryService();
        Agent req = new Agent(null, "alpha-agent", "VIRTUAL", "ACTIVE");
        req.setEndpoint("http://localhost:7001");
        req.setCapabilities(Set.of("search", "summarize"));
        registry.register(req);

        CircuitBreakerRegistry cbReg = CircuitBreakerRegistry.of(CircuitBreakerConfig.ofDefaults());
        BulkheadRegistry bhReg = BulkheadRegistry.of(BulkheadConfig.custom().maxConcurrentCalls(5).build());
        TimeLimiterRegistry tlReg = TimeLimiterRegistry.of(TimeLimiterConfig.custom().timeoutDuration(Duration.ofSeconds(2)).build());

        ExternalAgentGatewayService gateway = new ExternalAgentGatewayService(cbReg, bhReg, tlReg);
        try {
            AgentTaskService taskService = new AgentTaskService(executor);
            DashboardMetricsService dashboard = new DashboardMetricsService(
                    registry, taskService, gateway, cbReg, bhReg, tlReg, "node-test"
            );

            DashboardMetricsService.DashboardSnapshot snap = dashboard.captureSnapshot();
            assertEquals("node-test", snap.nodeId());
            assertEquals(1, snap.registeredAgentsCount());
            assertEquals("CLOSED", snap.circuitBreakerState());
            assertEquals(5, snap.bulkheadMaxPermits());
            assertTrue(snap.heapMaxMb() > 0);

            String frame = dashboard.renderTerminalFrame();
            assertTrue(frame.contains("HIGH-CONCURRENCY AGENT ORCHESTRATOR"));
            assertTrue(frame.contains("alpha-agent"));
            assertTrue(frame.contains("CLOSED"));
        } finally {
            gateway.shutdown();
        }
    }

    @Test
    void recordsFailureProbeAndUpdatesCircuitBreakerMetrics() {
        AgentRegistryService registry = new AgentRegistryService();
        CircuitBreakerRegistry cbReg = CircuitBreakerRegistry.of(CircuitBreakerConfig.ofDefaults());
        BulkheadRegistry bhReg = BulkheadRegistry.of(BulkheadConfig.custom().maxConcurrentCalls(4).build());
        TimeLimiterRegistry tlReg = TimeLimiterRegistry.of(TimeLimiterConfig.custom().timeoutDuration(Duration.ofSeconds(2)).build());

        ExternalAgentGatewayService gateway = new ExternalAgentGatewayService(cbReg, bhReg, tlReg);
        try {
            AgentTaskService taskService = new AgentTaskService(executor);
            DashboardMetricsService dashboard = new DashboardMetricsService(
                    registry, taskService, gateway, cbReg, bhReg, tlReg, "node-test"
            );

            String probe = dashboard.triggerSimulatedFailureProbe();
            assertTrue(probe.startsWith("FALLBACK"));
            assertEquals(4, dashboard.captureSnapshot().bulkheadAvailablePermits());
        } finally {
            gateway.shutdown();
        }
    }
}