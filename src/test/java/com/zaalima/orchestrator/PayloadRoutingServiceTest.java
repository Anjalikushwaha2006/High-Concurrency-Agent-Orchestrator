
package com.zaalima.orchestrator;

import com.zaalima.orchestrator.model.Agent;
import com.zaalima.orchestrator.model.TaskPayload;
import com.zaalima.orchestrator.model.TaskRoutingResponse;
import com.zaalima.orchestrator.service.AgentRegistryService;
import com.zaalima.orchestrator.service.NodeLoadBalancerService;
import com.zaalima.orchestrator.service.NodeUtilizationTracker;
import com.zaalima.orchestrator.service.PayloadRoutingService;

import tools.jackson.databind.json.JsonMapper;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PayloadRoutingServiceTest {

    private AgentRegistryService registry;
    private NodeUtilizationTracker tracker;
    private NodeLoadBalancerService loadBalancer;
    private PayloadRoutingService routingService;
    private HttpServer server;

    private volatile String receivedPayload;

    @BeforeEach
    void setUp() throws Exception {

        registry = new AgentRegistryService();
        tracker = new NodeUtilizationTracker();
        loadBalancer = new NodeLoadBalancerService(
                registry, tracker);

        server = HttpServer.create(
                new InetSocketAddress("localhost", 0), 0);

        server.createContext("/api/tasks/execute", exchange -> {

            receivedPayload = new String(
                    exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8);

            String response = """
                    {
                      "taskId": "task-101",
                      "agentId": "agent-1",
                      "status": "COMPLETED",
                      "result": "Task processed successfully"
                    }
                    """;

            byte[] responseBytes =
                    response.getBytes(StandardCharsets.UTF_8);

            exchange.sendResponseHeaders(
                    200, responseBytes.length);

            try (var output = exchange.getResponseBody()) {
                output.write(responseBytes);
            }
        });

        server.start();

        Agent agent = new Agent(
                "agent-1",
                "Agent One",
                "WORKER",
                "ACTIVE");

        agent.setEndpoint(
                "http://localhost:"
                        + server.getAddress().getPort());

        registry.register(agent);

        routingService = new PayloadRoutingService(
                loadBalancer,
                JsonMapper.builder().build());
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void shouldSendPayloadToSelectedNode() throws Exception {

        TaskPayload payload = new TaskPayload(
                "task-101",
                "PROCESS",
                Map.of("message", "Process this task"));

        TaskRoutingResponse response =
                routingService.routeTask(payload);

        assertNotNull(receivedPayload);
        assertTrue(receivedPayload.contains("task-101"));
        assertTrue(receivedPayload.contains(
                "Process this task"));

        assertEquals("task-101", response.getTaskId());
        assertEquals("agent-1", response.getAgentId());
        assertEquals("COMPLETED", response.getStatus());

        assertEquals(
                0, tracker.getUtilization("agent-1"));
    }

    @Test
    void shouldReleaseNodeAfterSuccessfulRouting()
            throws Exception {

        TaskPayload payload = new TaskPayload(
                "task-102",
                "PROCESS",
                Map.of("message", "Test utilization"));

        routingService.routeTask(payload);

        assertEquals(
                0, tracker.getUtilization("agent-1"));
    }

    @Test
    void shouldReleaseNodeWhenAgentReturnsError() {

        server.removeContext("/api/tasks/execute");

        server.createContext("/api/tasks/execute", exchange -> {
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });

        TaskPayload payload = new TaskPayload(
                "task-103",
                "PROCESS",
                Map.of("message", "Test failure"));

        assertThrows(
                IllegalStateException.class,
                () -> routingService.routeTask(payload));

        assertEquals(
                0, tracker.getUtilization("agent-1"));
    }
}
