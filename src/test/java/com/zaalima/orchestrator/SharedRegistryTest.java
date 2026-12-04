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
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

/** Proves the REST controller and the gRPC service really share ONE registry, and that it is safe to share. */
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

    /** A valid REST registration request. */
    private static Agent restAgent(String id, String name) {
        Agent a = new Agent(id, name, "analytics", null);
        a.setEndpoint("http://localhost:7001");
        a.setCapabilities(Set.of("analytics"));
        return a;
    }

    private static int statusOf(Runnable call) {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, call::run);
        return ex.getStatusCode().value();
    }

    // ---------- sharing ----------

    @Test
    void agentRegisteredOverRestIsVisibleOverGrpc() {
        Agent saved = rest.registerAgent(restAgent(null, "rest-agent"));
        assertNotNull(saved.getAgentId());
        assertEquals("ACTIVE", saved.getStatus());

        var seen = grpc.listAgents();
        assertEquals(1, seen.size());
        assertEquals(saved.getAgentId(), seen.get(0).getAgentId());
        assertEquals("rest-agent", seen.get(0).getName());
        assertEquals("http://localhost:7001", seen.get(0).getEndpoint());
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

    // ---------- callers can never change the stored agents ----------

    @Test
    void clearingTheReturnedMapDoesNotTouchTheRegistry() {
        rest.registerAgent(restAgent(null, "a"));
        rest.getAllAgents().clear();
        assertEquals(1, registry.count());
    }

    @Test
    void modifyingAgentsReturnedByRestOrRegistryDoesNotChangeTheStoredAgent() {
        Agent saved = rest.registerAgent(restAgent("agent-1", "original-name"));   // the REST response
        Instant originalHeartbeat = saved.getLastHeartbeat();

        // change EVERY field of every kind of returned object
        tamper(saved);                                          // 1) the REST response of register
        tamper(rest.getAllAgents().get("agent-1"));             // 2) the REST list (snapshot)
        tamper(registry.snapshot().get("agent-1"));             // 3) snapshot() directly
        registry.all().forEach(SharedRegistryTest::tamper);     // 4) all()
        tamper(registry.find("agent-1").orElseThrow());         // 5) find()
        tamper(registry.heartbeat("agent-1").orElseThrow());    // 6) heartbeat()

        // the stored agent is untouched (only the heartbeat time may have moved forward)
        Agent stored = registry.find("agent-1").orElseThrow();
        assertEquals("agent-1", stored.getAgentId());
        assertEquals("original-name", stored.getAgentName());
        assertEquals("analytics", stored.getAgentType());
        assertEquals("ACTIVE", stored.getStatus());
        assertEquals("http://localhost:7001", stored.getEndpoint());
        assertEquals(Set.of("analytics"), stored.getCapabilities());
        assertFalse(stored.getLastHeartbeat().isBefore(originalHeartbeat));
        assertTrue(stored.getLastHeartbeat().isBefore(Instant.now().plusSeconds(60)), "tampered heartbeat time leaked in");

        // ... and gRPC sees the original values too
        var viaGrpc = grpc.listAgents().get(0);
        assertEquals("original-name", viaGrpc.getName());
        assertEquals("http://localhost:7001", viaGrpc.getEndpoint());
    }

    private static void tamper(Agent a) {
        a.setAgentId("hacked-id");
        a.setAgentName("hacked-name");
        a.setAgentType("hacked-type");
        a.setStatus("HACKED");
        a.setEndpoint("http://hacked.example");
        a.setCapabilities(Set.of("hacked"));
        a.setRegisteredAt(Instant.parse("2000-01-01T00:00:00Z"));
        a.setLastHeartbeat(Instant.parse("2999-01-01T00:00:00Z"));
    }

    @Test
    void capabilitiesOfAReturnedAgentCannotBeChangedInPlace() {
        Agent saved = rest.registerAgent(restAgent(null, "a"));
        assertThrows(UnsupportedOperationException.class, () -> saved.getCapabilities().add("x"));
        assertThrows(UnsupportedOperationException.class,
                () -> rest.getAllAgents().get(saved.getAgentId()).getCapabilities().clear());
        assertEquals(Set.of("analytics"), registry.find(saved.getAgentId()).orElseThrow().getCapabilities());
    }

    @Test
    void changingTheRequestObjectAfterRegistrationDoesNotChangeTheStoredAgent() {
        Agent request = restAgent("agent-2", "before");
        rest.registerAgent(request);
        request.setAgentName("after");
        request.setEndpoint("http://changed.example");
        assertEquals("before", registry.find("agent-2").orElseThrow().getAgentName());
        assertEquals("http://localhost:7001", registry.find("agent-2").orElseThrow().getEndpoint());
    }

    // ---------- validation on the REST path ----------

    @Test
    void restRejectsMissingOrBlankName() {
        assertEquals(400, statusOf(() -> rest.registerAgent(restAgent(null, null))));
        assertEquals(400, statusOf(() -> rest.registerAgent(restAgent(null, ""))));
        assertEquals(400, statusOf(() -> rest.registerAgent(restAgent(null, "   "))));
        assertEquals(400, statusOf(() -> rest.registerAgent(restAgent(null, "n".repeat(101)))));
        assertEquals(0, registry.count());
    }

    @Test
    void restRejectsMissingOrInvalidEndpoint() {
        for (String bad : new String[] {null, "", "   ", "not-a-url", "ftp://host", "http://"}) {
            Agent a = restAgent(null, "agent");
            a.setEndpoint(bad);
            assertEquals(400, statusOf(() -> rest.registerAgent(a)), "endpoint should be rejected: '" + bad + "'");
        }
        assertEquals(0, registry.count());
    }

    @Test
    void restRejectsTooLongAgentId() {
        assertEquals(400, statusOf(() -> rest.registerAgent(restAgent("x".repeat(129), "agent"))));
        assertFalse(rest.registerAgent(restAgent("x".repeat(128), "agent")).getAgentId().isBlank());
    }

    // ---------- duplicate ids ----------

    @Test
    void restRejectsDuplicateIdAndKeepsTheOriginalAgent() {
        rest.registerAgent(restAgent("agent-1", "first"));
        assertEquals(409, statusOf(() -> rest.registerAgent(restAgent("agent-1", "second"))));

        assertEquals(1, registry.count());
        assertEquals("first", registry.find("agent-1").orElseThrow().getAgentName());   // NOT overwritten
        assertEquals("first", grpc.listAgents().get(0).getName());
    }

    @Test
    void anIdFreedByDeregisterCanBeUsedAgain() {
        rest.registerAgent(restAgent("agent-1", "first"));
        assertTrue(grpc.deregister("agent-1"));
        rest.registerAgent(restAgent("agent-1", "second"));
        assertEquals("second", registry.find("agent-1").orElseThrow().getAgentName());
    }
}
