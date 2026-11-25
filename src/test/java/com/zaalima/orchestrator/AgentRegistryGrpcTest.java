package com.zaalima.orchestrator;

import static org.junit.jupiter.api.Assertions.*;

import com.zaalima.orchestrator.grpc.AgentRegistryGrpcService;
import com.zaalima.orchestrator.grpc.RegistrationKeyInterceptor;
import com.zaalima.orchestrator.grpc.client.AgentRegistryClient;
import com.zaalima.orchestrator.service.AgentRegistryService;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.ServerInterceptors;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Runs a real gRPC server + client in memory (no ports needed) with the real auth interceptor.
 * Every client and the server are closed after each test, so nothing leaks between tests.
 */
class AgentRegistryGrpcTest {

    private static final String KEY = "secret";

    private Server server;
    private final List<ManagedChannel> channels = new ArrayList<>();
    private final List<AgentRegistryClient> clients = new ArrayList<>();
    private String serverName;

    @BeforeEach
    void start() throws IOException {
        var service = new AgentRegistryGrpcService(new AgentRegistryService(), 15);
        serverName = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(serverName).directExecutor()
                .addService(ServerInterceptors.intercept(service, new RegistrationKeyInterceptor(KEY)))
                .build().start();
    }

    @AfterEach
    void stop() throws InterruptedException {
        for (AgentRegistryClient c : clients) {
            c.close();                                   // closes its channel too
        }
        for (ManagedChannel ch : channels) {
            ch.shutdownNow();
            ch.awaitTermination(5, TimeUnit.SECONDS);
        }
        server.shutdownNow();
        assertTrue(server.awaitTermination(5, TimeUnit.SECONDS), "server did not shut down");
    }

    /** A client for the in-memory server; registered for cleanup. A null key sends no key header. */
    private AgentRegistryClient client(String key) {
        ManagedChannel channel = InProcessChannelBuilder.forName(serverName).directExecutor().build();
        channels.add(channel);
        AgentRegistryClient c = new AgentRegistryClient(channel, key);
        clients.add(c);
        return c;
    }

    private static Status.Code codeOf(Runnable call) {
        StatusRuntimeException ex = assertThrows(StatusRuntimeException.class, call::run);
        return ex.getStatus().getCode();
    }

    @Test
    void fullLifecycle() {
        var client = client(KEY);
        var reg = client.register("analytics-agent", "http://localhost:7001", List.of("analytics"));
        assertFalse(reg.getAgentId().isBlank());
        assertEquals(15, reg.getHeartbeatIntervalSeconds());

        assertTrue(client.heartbeat(reg.getAgentId()));
        assertEquals(1, client.listAgents().size());
        assertEquals("analytics-agent", client.listAgents().get(0).getName());

        assertTrue(client.deregister(reg.getAgentId()));
        assertTrue(client.listAgents().isEmpty());
        assertFalse(client.deregister(reg.getAgentId()));   // idempotent
    }

    @Test
    void timestampsAreAlwaysSet() {
        var client = client(KEY);
        client.register("a", "http://localhost:7001", List.of());
        var info = client.listAgents().get(0);
        assertTrue(info.getRegisteredAt().getSeconds() > 0, "registered_at must be set");
        assertTrue(info.getLastHeartbeat().getSeconds() > 0, "last_heartbeat must be set");
    }

    // ---------- authentication ----------

    @Test
    void wrongKeyIsUnauthenticated() {
        var client = client("WRONG");
        assertEquals(Status.Code.UNAUTHENTICATED, codeOf(client::listAgents));
    }

    @Test
    void missingKeyIsUnauthenticated() {
        var client = client(null);                          // sends no x-registration-key header at all
        assertEquals(Status.Code.UNAUTHENTICATED, codeOf(client::listAgents));
        assertEquals(Status.Code.UNAUTHENTICATED,
                codeOf(() -> client.register("a", "http://localhost:7001", List.of())));
        assertEquals(Status.Code.UNAUTHENTICATED, codeOf(() -> client.heartbeat("some-id")));
    }

    @Test
    void interceptorRefusesToBeCreatedWithoutAKey() {
        assertThrows(IllegalArgumentException.class, () -> new RegistrationKeyInterceptor(null));
        assertThrows(IllegalArgumentException.class, () -> new RegistrationKeyInterceptor(""));
        assertThrows(IllegalArgumentException.class, () -> new RegistrationKeyInterceptor("   "));
    }

    // ---------- validation ----------

    @Test
    void blankOrMissingNameIsInvalidArgument() {
        var client = client(KEY);
        assertEquals(Status.Code.INVALID_ARGUMENT, codeOf(() -> client.register("", "http://x.com", List.of())));
        assertEquals(Status.Code.INVALID_ARGUMENT, codeOf(() -> client.register("   ", "http://x.com", List.of())));
        assertEquals(Status.Code.INVALID_ARGUMENT,
                codeOf(() -> client.register("n".repeat(101), "http://x.com", List.of())));
    }

    @Test
    void invalidEndpointsAreInvalidArgument() {
        var client = client(KEY);
        for (String bad : List.of("", "   ", "not-a-url", "ftp://host", "http://", "://host", "http://a b.com")) {
            assertEquals(Status.Code.INVALID_ARGUMENT,
                    codeOf(() -> client.register("agent", bad, List.of())), "endpoint should be rejected: '" + bad + "'");
        }
        assertTrue(client.listAgents().isEmpty(), "nothing may be registered after rejected requests");
    }

    @Test
    void validEndpointsAreAccepted() {
        var client = client(KEY);
        for (String good : List.of("http://localhost:7001", "https://agents.example.com", "grpc://10.0.0.5:9000")) {
            assertFalse(client.register("agent", good, List.of()).getAgentId().isBlank());
        }
        assertEquals(3, client.listAgents().size());
    }

    @Test
    void blankAgentIdIsInvalidArgument() {
        var client = client(KEY);
        assertEquals(Status.Code.INVALID_ARGUMENT, codeOf(() -> client.heartbeat("")));
        assertEquals(Status.Code.INVALID_ARGUMENT, codeOf(() -> client.heartbeat("   ")));
        assertEquals(Status.Code.INVALID_ARGUMENT, codeOf(() -> client.deregister("")));
        assertEquals(Status.Code.INVALID_ARGUMENT, codeOf(() -> client.deregister("   ")));
    }

    @Test
    void heartbeatForUnknownAgentIsNotFound() {
        var client = client(KEY);
        assertEquals(Status.Code.NOT_FOUND, codeOf(() -> client.heartbeat("does-not-exist")));
    }

    // ---------- agent id length limit (128) ----------

    @Test
    void agentIdLongerThan128CharactersIsInvalidArgument() {
        var client = client(KEY);
        String tooLong = "a".repeat(129);
        assertEquals(Status.Code.INVALID_ARGUMENT, codeOf(() -> client.heartbeat(tooLong)));
        assertEquals(Status.Code.INVALID_ARGUMENT, codeOf(() -> client.deregister(tooLong)));
    }

    @Test
    void agentIdOfExactly128CharactersIsAcceptedAsFormat() {
        var client = client(KEY);
        String maxLength = "a".repeat(128);
        assertEquals(Status.Code.NOT_FOUND, codeOf(() -> client.heartbeat(maxLength)));   // valid format, just unknown
        assertFalse(client.deregister(maxLength));                                       // valid format, nothing to remove
    }

    // ---------- wrong key on EVERY call, including register ----------

    @Test
    void wrongKeyIsRejectedOnRegisterAndNothingGetsRegistered() {
        var wrong = client("WRONG");
        assertEquals(Status.Code.UNAUTHENTICATED,
                codeOf(() -> wrong.register("sneaky-agent", "http://localhost:7001", List.of("x"))));

        var good = client(KEY);
        assertTrue(good.listAgents().isEmpty(), "a rejected registration must not create an agent");
    }

    @Test
    void wrongKeyIsRejectedOnHeartbeatAndDeregisterOfARealAgent() {
        var good = client(KEY);
        var reg = good.register("real-agent", "http://localhost:7001", List.of());

        var wrong = client("WRONG");
        assertEquals(Status.Code.UNAUTHENTICATED, codeOf(() -> wrong.heartbeat(reg.getAgentId())));
        assertEquals(Status.Code.UNAUTHENTICATED, codeOf(() -> wrong.deregister(reg.getAgentId())));
        assertEquals(1, good.listAgents().size(), "the agent must still be registered");
    }

    @Test
    void emptyKeyIsRejectedOnRegister() {
        var empty = client("");
        assertEquals(Status.Code.UNAUTHENTICATED,
                codeOf(() -> empty.register("a", "http://localhost:7001", List.of())));
    }
}
