package com.zaalima.orchestrator.service;

import com.zaalima.orchestrator.model.Agent;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.RuntimeMXBean;
import java.lang.management.ThreadMXBean;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class DashboardMetricsService {

    private final AgentRegistryService registryService;
    private final AgentTaskService taskService;
    private final ExternalAgentGatewayService gatewayService;
    private final CircuitBreaker circuitBreaker;
    private final Bulkhead bulkhead;
    private final TimeLimiter timeLimiter;
    private final String nodeId;

    private final AtomicInteger inFlightVirtualTasks = new AtomicInteger(0);
    private final AtomicLong totalCompletedTasks = new AtomicLong(0);
    private final AtomicLong totalFailedTasks = new AtomicLong(0);
    private final AtomicLong lastBurstDurationMs = new AtomicLong(0);

    public DashboardMetricsService(
            AgentRegistryService registryService,
            AgentTaskService taskService,
            ExternalAgentGatewayService gatewayService,
            CircuitBreakerRegistry circuitBreakerRegistry,
            BulkheadRegistry bulkheadRegistry,
            TimeLimiterRegistry timeLimiterRegistry,
            @Value("${orchestrator.node-id:node-1}") String nodeId
    ) {
        this.registryService = registryService;
        this.taskService = taskService;
        this.gatewayService = gatewayService;
        this.circuitBreaker = circuitBreakerRegistry.circuitBreaker(ExternalAgentGatewayService.INSTANCE_NAME);
        this.bulkhead = bulkheadRegistry.bulkhead(ExternalAgentGatewayService.INSTANCE_NAME);
        this.timeLimiter = timeLimiterRegistry.timeLimiter(ExternalAgentGatewayService.INSTANCE_NAME);
        this.nodeId = nodeId;
    }

    public record DashboardSnapshot(
            String nodeId,
            Instant timestamp,
            long uptimeSeconds,
            int availableProcessors,
            long heapUsedMb,
            long heapMaxMb,
            double heapUtilizationPct,
            int platformThreadCount,
            int peakPlatformThreadCount,
            int inFlightVirtualTasks,
            long totalCompletedTasks,
            long totalFailedTasks,
            long lastBurstDurationMs,
            int registeredAgentsCount,
            List<Agent> agents,
            String circuitBreakerState,
            float circuitBreakerFailureRate,
            int bulkheadAvailablePermits,
            int bulkheadMaxPermits,
            long timeLimiterTimeoutMs
    ) {}

    public DashboardSnapshot captureSnapshot() {
        MemoryMXBean memoryBean = ManagementFactory.getMemoryMXBean();
        ThreadMXBean threadBean = ManagementFactory.getThreadMXBean();
        RuntimeMXBean runtimeBean = ManagementFactory.getRuntimeMXBean();

        long usedBytes = memoryBean.getHeapMemoryUsage().getUsed();
        long maxBytes = Math.max(1L, memoryBean.getHeapMemoryUsage().getMax());
        long heapUsedMb = usedBytes / (1024 * 1024);
        long heapMaxMb = maxBytes / (1024 * 1024);
        double heapPct = (usedBytes * 100.0) / maxBytes;

        List<Agent> agents = registryService.all();
        int maxPermits = bulkhead.getBulkheadConfig().getMaxConcurrentCalls();
        int availablePermits = bulkhead.getMetrics().getAvailableConcurrentCalls();
        long timeoutMs = timeLimiter.getTimeLimiterConfig().getTimeoutDuration().toMillis();

        return new DashboardSnapshot(
                nodeId,
                Instant.now(),
                runtimeBean.getUptime() / 1000L,
                Runtime.getRuntime().availableProcessors(),
                heapUsedMb,
                heapMaxMb,
                Math.round(heapPct * 10.0) / 10.0,
                threadBean.getThreadCount(),
                threadBean.getPeakThreadCount(),
                inFlightVirtualTasks.get(),
                totalCompletedTasks.get(),
                totalFailedTasks.get(),
                lastBurstDurationMs.get(),
                agents.size(),
                agents,
                circuitBreaker.getState().name(),
                Math.max(0f, circuitBreaker.getMetrics().getFailureRate()),
                availablePermits,
                maxPermits,
                timeoutMs
        );
    }

    public CompletableFuture<String> triggerVirtualThreadBurst(int count) {
        inFlightVirtualTasks.addAndGet(count);
        long start = System.currentTimeMillis();
        return CompletableFuture.supplyAsync(() -> {
            try {
                List<String> results = taskService.executeAgents(count);
                long elapsed = System.currentTimeMillis() - start;
                lastBurstDurationMs.set(elapsed);
                totalCompletedTasks.addAndGet(results.size());
                return "Completed " + results.size() + " virtual thread tasks in " + elapsed + " ms";
            } catch (Exception ex) {
                totalFailedTasks.addAndGet(count);
                return "Burst failed: " + ex.getMessage();
            } finally {
                inFlightVirtualTasks.addAndGet(-count);
            }
        });
    }

    public String triggerSimulatedFailureProbe() {
        return gatewayService.invokeExternalAgent("probe-agent", "health-check", true, 50)
                .join();
    }

    public String renderTerminalFrame() {
        DashboardSnapshot s = captureSnapshot();
        int activePermits = Math.max(0, s.bulkheadMaxPermits() - s.bulkheadAvailablePermits());
        String heapBar = buildProgressBar(s.heapUtilizationPct(), 24);
        String bulkheadBar = buildProgressBar(
                s.bulkheadMaxPermits() == 0 ? 0 : (activePermits * 100.0) / s.bulkheadMaxPermits(),
                24
        );

        StringBuilder sb = new StringBuilder();
        sb.append("+------------------------------------------------------------------------------+\n");
        sb.append(String.format("|  HIGH-CONCURRENCY AGENT ORCHESTRATOR  |  Node: %-12s | Up: %6ds  |\n",
                s.nodeId(), s.uptimeSeconds()));
        sb.append("+------------------------------------------------------------------------------+\n");
        sb.append(String.format("|  VIRTUAL THREAD EXECUTION ENGINE                                             |\n"));
        sb.append(String.format("|    In-Flight Virtual Tasks : %-8d   Completed Tasks : %-12d     |\n",
                s.inFlightVirtualTasks(), s.totalCompletedTasks()));
        sb.append(String.format("|    Failed Tasks            : %-8d   Last Burst Time : %-8d ms  |\n",
                s.totalFailedTasks(), s.lastBurstDurationMs()));
        sb.append(String.format("|    Platform Carrier Threads: %-8d   Peak Carrier    : %-12d     |\n",
                s.platformThreadCount(), s.peakPlatformThreadCount()));
        sb.append("+------------------------------------------------------------------------------+\n");
        sb.append(String.format("|  NODE & JVM RESOURCE UTILIZATION                                             |\n"));
        sb.append(String.format("|    Heap Memory : %4d / %4d MB  [%s] %5.1f%%       |\n",
                s.heapUsedMb(), s.heapMaxMb(), heapBar, s.heapUtilizationPct()));
        sb.append(String.format("|    CPU Cores   : %-4d               Registered Agents: %-11d     |\n",
                s.availableProcessors(), s.registeredAgentsCount()));
        sb.append("+------------------------------------------------------------------------------+\n");
        sb.append(String.format("|  RESILIENCE4J FAILURE ISOLATION (externalAgentApi)                           |\n"));
        sb.append(String.format("|    Circuit Breaker : %-10s     Failure Rate    : %5.1f%%               |\n",
                s.circuitBreakerState(), s.circuitBreakerFailureRate()));
        sb.append(String.format("|    Bulkhead Load   : %2d / %2d calls [%s] Timeout: %4dms |\n",
                activePermits, s.bulkheadMaxPermits(), bulkheadBar, s.timeLimiterTimeoutMs()));
        sb.append("+------------------------------------------------------------------------------+\n");
        sb.append("|  ACTIVE CLUSTER AGENTS (Latest 5)                                            |\n");
        if (s.agents().isEmpty()) {
            sb.append("|    (No agents registered yet - press [3] to register a demo agent)           |\n");
        } else {
            int limit = Math.min(5, s.agents().size());
            for (int i = 0; i < limit; i++) {
                Agent a = s.agents().get(i);
                long hbAge = a.getLastHeartbeat() == null ? 0 : Duration.between(a.getLastHeartbeat(), Instant.now()).toSeconds();
                sb.append(String.format("|    - %-18s | %-6s | %-26s | hb: %3ds ago |\n",
                        truncate(a.getAgentName(), 18),
                        truncate(a.getAgentType(), 6),
                        truncate(a.getEndpoint(), 26),
                        hbAge));
            }
        }
        sb.append("+------------------------------------------------------------------------------+\n");
        sb.append("|  CONTROLS: [1] 50 VT Burst  [2] 500 VT Burst  [3] Add Agent  [4] Fail Probe  |\n");
        sb.append("|            [r] Refresh Now  [q] Exit Dashboard                               |\n");
        sb.append("+------------------------------------------------------------------------------+");
        return sb.toString();
    }

    private String buildProgressBar(double percentage, int width) {
        double clamped = Math.max(0.0, Math.min(100.0, percentage));
        int filled = (int) Math.round((clamped / 100.0) * width);
        return "#".repeat(filled) + "-".repeat(Math.max(0, width - filled));
    }

    private String truncate(String val, int maxLen) {
        if (val == null) return "";
        return val.length() <= maxLen ? val : val.substring(0, maxLen - 3) + "...";
    }
}