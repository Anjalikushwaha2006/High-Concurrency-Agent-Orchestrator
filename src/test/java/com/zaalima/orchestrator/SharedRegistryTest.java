package com.zaalima.orchestrator;

import static org.junit.jupiter.api.Assertions.*;

import com.zaalima.orchestrator.controller.AgentController;
import com.zaalima.orchestrator.grpc.AgentRegistryGrpcService;
import com.zaalima.orchestrator.grpc.RegistrationKeyInterceptor;
import com.zaalima.orchestrator.grpc.client.AgentRegistryClient;
import com.zaalima.orchestrator.model.Agent;
import com.zaalima.orchestrator.service.AgentRegistryService;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.ServerInterceptors;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Proves the REST controller and the gRPC service really share ONE registry. */
class SharedRegistryTest {

    private AgentRegistryService registry;
    private AgentController rest;
    private Server server;
    private AgentRegistryClient grpc;

    @BeforeEach
    void start() throws IOException {
        registry = new AgentRegistryService();
        rest = new AgentController(registry);
        var service = new AgentRegistryGrpcService(registry, 15);
        String name = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(name).directExecutor()
                .addService(ServerInterceptors.intercept(service, new RegistrationKeyInterceptor("secret")))
                .build().start();
        ManagedChannel channel = InProcessChannelBuilder.forName(name).directExecutor().build();
        grpc = new AgentRegistryClient(channel, "secret");
    }

    @AfterEach
    void stop() throws InterruptedException {
        grpc.close();
        server.shutdownNow();
        server.awaitTermination(5, TimeUnit.SECONDS);
    }

    @Test
    void agentRegisteredOverRestIsVisibleOverGrpc() {
        Agent saved = rest.registerAgent(new Agent(null, "rest-agent", "analytics", null));
        assertNotNull(saved.getAgentId());
        assertEquals("ACTIVE", saved.getStatus());

        var seen = grpc.listAgents();
        assertEquals(1, seen.size());
        assertEquals(saved.getAgentId(), seen.get(0).getAgentId());
        assertEquals("rest-agent", seen.get(0).getName());
        assertTrue(seen.get(0).getRegisteredAt().getSeconds() > 0, "REST-registered agents must have timestamps too");
        assertTrue(grpc.heartbeat(saved.getAgentId()), "gRPC heartbeat works for a REST-registered agent");
    }

    @Test
    void agentRegisteredOverGrpcIsVisibleOverRest() {
        var reg = grpc.register("grpc-agent", "http://localhost:7001", List.of("analytics"));

        assertTrue(rest.getAllAgents().containsKey(reg.getAgentId()));
        Agent seen = rest.getAllAgents().get(reg.getAgentId());
        assertEquals("grpc-agent", seen.getAgentName());
        assertEquals("http://localhost:7001", seen.getEndpoint());
        assertTrue(seen.getCapabilities().contains("analytics"));
    }

    @Test
    void deregisterOverGrpcRemovesItFromRest() {
        var reg = grpc.register("grpc-agent", "http://localhost:7001", List.of());
        assertTrue(grpc.deregister(reg.getAgentId()));
        assertTrue(rest.getAllAgents().isEmpty());
        assertEquals(0, registry.count());
    }

    @Test
    void restResponseCannotModifyTheRegistry() {
        rest.registerAgent(new Agent(null, "a", "t", null));
        rest.getAllAgents().clear();                         // modifying the returned copy ...
        assertEquals(1, registry.count());                   // ... must not touch the real registry
    }
}
