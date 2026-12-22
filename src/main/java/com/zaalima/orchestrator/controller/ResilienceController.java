package com.zaalima.orchestrator.controller;

import com.zaalima.orchestrator.service.ExternalAgentGatewayService;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

@RestController
@RequestMapping("/api/resilience")
public class ResilienceController {

    private final ExternalAgentGatewayService gatewayService;
    private final CircuitBreakerRegistry circuitBreakerRegistry;
    private final BulkheadRegistry bulkheadRegistry;

    public ResilienceController(
            ExternalAgentGatewayService gatewayService,
            CircuitBreakerRegistry circuitBreakerRegistry,
            BulkheadRegistry bulkheadRegistry
    ) {
        this.gatewayService = gatewayService;
        this.circuitBreakerRegistry = circuitBreakerRegistry;
        this.bulkheadRegistry = bulkheadRegistry;
    }

    @PostMapping("/execute")
    public CompletableFuture<Map<String, Object>> executeProtectedCall(
            @RequestParam(defaultValue = "agent-1") String agentId,
            @RequestParam(defaultValue = "ping-task") String payload,
            @RequestParam(defaultValue = "false") boolean simulateFailure,
            @RequestParam(defaultValue = "50") long delayMs
    ) {
        return gatewayService.invokeExternalAgent(agentId, payload, simulateFailure, delayMs)
                .thenApply(result -> {
                    CircuitBreaker cb = circuitBreakerRegistry.circuitBreaker(ExternalAgentGatewayService.INSTANCE_NAME);
                    Bulkhead bh = bulkheadRegistry.bulkhead(ExternalAgentGatewayService.INSTANCE_NAME);

                    Map<String, Object> response = new LinkedHashMap<>();
                    response.put("agentId", agentId);
                    response.put("result", result);
                    response.put("circuitBreakerState", cb.getState().name());
                    response.put("availableBulkheadPermissions", bh.getMetrics().getAvailableConcurrentCalls());
                    return response;
                });
    }

    @GetMapping("/status")
    public Map<String, Object> getResilienceStatus() {
        CircuitBreaker cb = circuitBreakerRegistry.circuitBreaker(ExternalAgentGatewayService.INSTANCE_NAME);
        Bulkhead bh = bulkheadRegistry.bulkhead(ExternalAgentGatewayService.INSTANCE_NAME);

        Map<String, Object> status = new LinkedHashMap<>();
        status.put("circuitBreakerName", cb.getName());
        status.put("circuitBreakerState", cb.getState().name());
        status.put("failureRate", cb.getMetrics().getFailureRate());
        status.put("bufferedCalls", cb.getMetrics().getNumberOfBufferedCalls());
        status.put("failedCalls", cb.getMetrics().getNumberOfFailedCalls());
        status.put("bulkheadAvailableConcurrentCalls", bh.getMetrics().getAvailableConcurrentCalls());
        status.put("bulkheadMaxAllowedConcurrentCalls", bh.getMetrics().getMaxAllowedConcurrentCalls());
        return status;
    }
}
