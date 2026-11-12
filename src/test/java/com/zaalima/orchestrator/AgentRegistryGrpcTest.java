package com.zaalima.orchestrator;

import static org.junit.jupiter.api.Assertions.*;

import com.zaalima.orchestrator.config.GrpcSecurityConfig;
import com.zaalima.orchestrator.config.OrchestratorProperties;
import com.zaalima.orchestrator.grpc.AgentRegistryGrpcService;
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
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs a real gRPC server + client in memory (no ports needed) with the real auth interceptor. */
class AgentRegistryGrpcTest {

    private Server server;
    private ManagedChannel channel;

    @BeforeEach
    void start() throws IOException {
        var props = new OrchestratorProperties(15, new OrchestratorProperties.Security("secret"));
        var service = new AgentRegistryGrpcService(new AgentRegistryService(), props);
        String name = InProcessServerBuilder.generateName();
        server = InProcessServerBuilder.forName(name).directExecutor()
                .addService(ServerInterceptors.intercept(service,
                        new GrpcSecurityConfig().registrationKeyInterceptor(props)))
                .build().start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
    }

    @AfterEach
    void stop() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @Test
    void fullLifecycle() {
        var client = new AgentRegistryClient(channel, "secret");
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
    void wrongKeyIsUnauthenticated() {
        var client = new AgentRegistryClient(channel, "WRONG");
        var ex = assertThrows(StatusRuntimeException.class, () -> client.listAgents());
        assertEquals(Status.Code.UNAUTHENTICATED, ex.getStatus().getCode());
    }

    @Test
    void blankNameIsInvalidArgument() {
        var client = new AgentRegistryClient(channel, "secret");
        var ex = assertThrows(StatusRuntimeException.class, () -> client.register("", "http://x", List.of()));
        assertEquals(Status.Code.INVALID_ARGUMENT, ex.getStatus().getCode());
    }

    @Test
    void heartbeatForUnknownAgentIsNotFound() {
        var client = new AgentRegistryClient(channel, "secret");
        var ex = assertThrows(StatusRuntimeException.class, () -> client.heartbeat("does-not-exist"));
        assertEquals(Status.Code.NOT_FOUND, ex.getStatus().getCode());
    }
}
