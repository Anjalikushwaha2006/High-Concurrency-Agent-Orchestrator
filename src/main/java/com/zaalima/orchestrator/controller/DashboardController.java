package com.zaalima.orchestrator.controller;

import com.zaalima.orchestrator.service.DashboardMetricsService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardMetricsService metricsService;

    public DashboardController(DashboardMetricsService metricsService) {
        this.metricsService = metricsService;
    }

    @GetMapping("/snapshot")
    public DashboardMetricsService.DashboardSnapshot snapshot() {
        return metricsService.captureSnapshot();
    }

    @GetMapping(value = "/render", produces = MediaType.TEXT_PLAIN_VALUE)
    public String renderPlainText() {
        return metricsService.renderTerminalFrame();
    }

    @PostMapping("/burst/{count}")
    public ResponseEntity triggerBurst(@PathVariable int count) {
        if (count <= 0 || count > 10000) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "count must be between 1 and 10000"
            ));
        }
        metricsService.triggerVirtualThreadBurst(count);
        return ResponseEntity.accepted().body(Map.of(
                "status", "DISPATCHED",
                "virtualThreadsRequested", count
        ));
    }
}