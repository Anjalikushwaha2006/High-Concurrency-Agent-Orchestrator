package com.zaalima.orchestrator.grpc.client;

import com.zaalima.orchestrator.grpc.RegisterResponse;
import io.grpc.StatusRuntimeException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runnable demo: a fake agent that registers, sends heartbeats, and leaves cleanly on Ctrl+C.
 *
 * 1. Start the orchestrator:   set ORCHESTRATOR_REGISTRATION_KEY, then  mvn spring-boot:run
 * 2. Run this class (IDE: right-click > Run 'DemoAgent.main()') with the SAME key, either as the
 *    ORCHESTRATOR_REGISTRATION_KEY environment variable or as the third program argument:
 *        localhost 9090 <key>
 *
 * Shutdown order (important): 1) stop the heartbeat thread, 2) deregister, 3) only then close the client.
 */
public class DemoAgent {

    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 9090;
        String key = args.length > 2 ? args[2] : System.getenv("ORCHESTRATOR_REGISTRATION_KEY");
        if (key == null || key.isBlank()) {
            System.err.println("No registration key. Set ORCHESTRATOR_REGISTRATION_KEY or pass it as the 3rd argument.");
            System.exit(1);
        }

        AgentRegistryClient client = new AgentRegistryClient(host, port, key);
        final RegisterResponse reg;
        try {
            reg = client.register("demo-agent", "http://localhost:7001", List.of("analytics", "user-profile"));
        } catch (RuntimeException e) {
            client.close();                       // do not leak the channel if registration fails
            throw e;
        }
        final String agentId = reg.getAgentId();
        System.out.println("Registered with id " + agentId);

        Thread heartbeat = Thread.ofVirtual().name("demo-agent-heartbeat").unstarted(
                () -> heartbeatLoop(client, agentId, reg.getHeartbeatIntervalSeconds() * 1000L));

        CountDownLatch finished = new CountDownLatch(1);
        AtomicBoolean shuttingDown = new AtomicBoolean(false);
        Runnable shutdown = () -> {
            if (!shuttingDown.compareAndSet(false, true)) {
                return;                           // already done (hook and main can both call this)
            }
            // 1) stop heartbeats first ... and check that the thread really stopped
            if (!ThreadStopper.interruptAndWait(heartbeat, Duration.ofSeconds(3))) {
                System.err.println("Warning: heartbeat thread is still running after 3 seconds "
                        + "(probably inside a gRPC call). Deregistering and closing the client anyway; "
                        + "any heartbeat still in flight will fail harmlessly.");
            }
            try {
                System.out.println("Deregistering...");
                client.deregister(agentId);       // 2) ... leave the cluster ...
            } catch (RuntimeException e) {
                System.err.println("Deregister failed: " + e.getMessage());
            } finally {
                client.close();                   // 3) ... and only now close the client.
                finished.countDown();
            }
        };
        Runtime.getRuntime().addShutdownHook(new Thread(shutdown, "demo-agent-shutdown"));

        heartbeat.start();
        System.out.println("Agents known to orchestrator: " + client.listAgents().size());
        try {
            finished.await();                     // run until Ctrl+C
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            shutdown.run();
        }
    }

    private static void heartbeatLoop(AgentRegistryClient client, String agentId, long intervalMillis) {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                Thread.sleep(intervalMillis);
                try {
                    System.out.println("heartbeat ack = " + client.heartbeat(agentId));
                } catch (StatusRuntimeException e) {
                    System.err.println("heartbeat failed: " + e.getStatus());   // keep going; next beat may succeed
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();   // normal stop signal from shutdown
        }
    }
}
