package com.zaalima.orchestrator.grpc.client;

import com.zaalima.orchestrator.grpc.RegisterResponse;
import java.util.List;

/**
 * Runnable demo: a fake agent that registers, sends heartbeats, and deregisters on Ctrl+C.
 *
 * 1. Start the orchestrator:  mvn spring-boot:run
 * 2. Run this class from your IDE (right-click > Run 'DemoAgent.main()'),
 *    optionally with program arguments:  localhost 9090 dev-only-change-me
 */
public class DemoAgent {

    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 9090;
        String key = args.length > 2 ? args[2] : "dev-only-change-me";

        try (AgentRegistryClient client = new AgentRegistryClient(host, port, key)) {
            RegisterResponse reg = client.register("demo-agent", "http://localhost:7001",
                    List.of("analytics", "user-profile"));
            System.out.println("Registered with id " + reg.getAgentId());

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                System.out.println("Deregistering...");
                client.deregister(reg.getAgentId());
            }));

            // Heartbeat loop on a virtual thread (cheap: an agent could even run thousands of these)
            Thread.ofVirtual().start(() -> {
                try {
                    while (true) {
                        Thread.sleep(reg.getHeartbeatIntervalSeconds() * 1000L);
                        System.out.println("heartbeat ack = " + client.heartbeat(reg.getAgentId()));
                    }
                } catch (InterruptedException ignored) {
                }
            });

            System.out.println("Agents known to orchestrator: " + client.listAgents().size());
            Thread.currentThread().join();   // run until Ctrl+C
        }
    }
}
