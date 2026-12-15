package com.zaalima.orchestrator.monitoring;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Read-only monitoring endpoints. */
@RestController
@RequestMapping("/api/monitoring")
public class MonitoringController {

    private final NodeMonitoringService monitoringService;

    public MonitoringController(NodeMonitoringService monitoringService) {
        this.monitoringService = monitoringService;
    }

    /** Node utilization + request execution statistics in one response. */
    @GetMapping("/summary")
    public MonitoringSummary summary() {
        return monitoringService.summary();
    }

    /** Just the nodes and how many tasks each is running. */
    @GetMapping("/nodes")
    public List<NodeStatus> nodes() {
        return monitoringService.nodes();
    }
}
