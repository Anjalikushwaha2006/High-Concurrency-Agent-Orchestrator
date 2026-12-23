package com.zaalima.orchestrator;

import com.zaalima.orchestrator.model.Agent;
import com.zaalima.orchestrator.service.AgentRegistryService;
import com.zaalima.orchestrator.service.DashboardMetricsService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@Component
@ConditionalOnProperty(name = "orchestrator.dashboard.enabled", havingValue = "true")
public class TerminalDashboardRunner implements CommandLineRunner {

    private final DashboardMetricsService metricsService;
    private final AgentRegistryService registryService;
    private final AtomicReference<String> statusBanner = new AtomicReference<>("Dashboard active. Ready for commands.");
    private final AtomicInteger demoAgentCounter = new AtomicInteger(1);

    public TerminalDashboardRunner(
            DashboardMetricsService metricsService,
            AgentRegistryService registryService
    ) {
        this.metricsService = metricsService;
        this.registryService = registryService;
    }

    @Override
    public void run(String... args) throws Exception {
        AtomicBoolean running = new AtomicBoolean(true);
        ScheduledExecutorService refresher = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "terminal-dashboard-refresher");
            t.setDaemon(true);
            return t;
        });

        refresher.scheduleAtFixedRate(() -> {
            if (running.get()) {
                printScreen();
            }
        }, 0, 1500, TimeUnit.MILLISECONDS);

        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        while (running.get()) {
            String line = reader.readLine();
            if (line == null) {
                break;
            }
            String cmd = line.trim().toLowerCase();
            switch (cmd) {
                case "1" -> {
                    statusBanner.set("Dispatching 50 Virtual Thread agent tasks...");
                    metricsService.triggerVirtualThreadBurst(50)
                            .thenAccept(statusBanner::set);
                    printScreen();
                }
                case "2" -> {
                    statusBanner.set("Dispatching 500 Virtual Thread high-concurrency tasks...");
                    metricsService.triggerVirtualThreadBurst(500)
                            .thenAccept(statusBanner::set);
                    printScreen();
                }
                case "3" -> {
                    int idx = demoAgentCounter.getAndIncrement();
                    Agent req = new Agent(null, "demo-worker-" + idx, "VIRTUAL", "ACTIVE");
                    req.setEndpoint("http://localhost:" + (7000 + idx));
                    req.setCapabilities(Set.of("nlp", "routing"));
                    Agent saved = registryService.register(req);
                    statusBanner.set("Registered agent: " + saved.getAgentName() + " (" + saved.getAgentId() + ")");
                    printScreen();
                }
                case "4" -> {
                    String probeResult = metricsService.triggerSimulatedFailureProbe();
                    statusBanner.set("Probe -> " + probeResult);
                    printScreen();
                }
                case "r" -> {
                    statusBanner.set("Refreshed manually.");
                    printScreen();
                }
                case "q" -> {
                    running.set(false);
                    statusBanner.set("Exited interactive dashboard.");
                    System.out.println("\n[Dashboard] Closed interactive terminal view. Server continues running.");
                }
                default -> {
                    if (!cmd.isEmpty()) {
                        statusBanner.set("Unknown key '" + cmd + "'. Use 1, 2, 3, 4, r, or q.");
                        printScreen();
                    }
                }
            }
        }
        refresher.shutdownNow();
    }

    private synchronized void printScreen() {
        System.out.print("\033[H\033[2J");
        System.out.flush();
        System.out.println(metricsService.renderTerminalFrame());
        System.out.println("Status: " + statusBanner.get());
        System.out.print("Command > ");
        System.out.flush();
    }
}