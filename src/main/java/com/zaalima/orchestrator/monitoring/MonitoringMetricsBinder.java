package com.zaalima.orchestrator.monitoring;

import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.stereotype.Component;

/**
 * Publishes the monitoring numbers as Micrometer meters, so they show up under /actuator/metrics
 * (and can be scraped by any metrics system). Spring Boot calls bindTo() automatically for every
 * MeterBinder bean.
 *
 * <pre>
 * orchestrator.nodes.total         registered nodes
 * orchestrator.nodes.active        nodes with status ACTIVE
 * orchestrator.tasks.inflight      tasks running on all nodes right now
 * orchestrator.requests.total      task requests received
 * orchestrator.requests.failed     task requests answered with a 4xx/5xx status
 * orchestrator.requests.max.ms     slowest task request so far (milliseconds)
 * </pre>
 */
@Component
public class MonitoringMetricsBinder implements MeterBinder {

    private final NodeMonitoringService nodes;
    private final ExecutionMonitor requests;

    public MonitoringMetricsBinder(NodeMonitoringService nodes, ExecutionMonitor requests) {
        this.nodes = nodes;
        this.requests = requests;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder("orchestrator.nodes.total", nodes, NodeMonitoringService::totalNodeCount)
                .description("Registered worker nodes")
                .register(registry);
        Gauge.builder("orchestrator.nodes.active", nodes, NodeMonitoringService::activeNodeCount)
                .description("Worker nodes with status ACTIVE")
                .register(registry);
        Gauge.builder("orchestrator.tasks.inflight", nodes, NodeMonitoringService::tasksInFlight)
                .description("Tasks currently running on all nodes")
                .register(registry);
        FunctionCounter.builder("orchestrator.requests.total", requests, m -> m.snapshot().total())
                .description("Task requests received")
                .register(registry);
        FunctionCounter.builder("orchestrator.requests.failed", requests, m -> m.snapshot().failed())
                .description("Task requests answered with a 4xx or 5xx status")
                .register(registry);
        Gauge.builder("orchestrator.requests.max.ms", requests, m -> m.snapshot().maxMillis())
                .description("Slowest task request so far, in milliseconds")
                .register(registry);
    }
}
