package com.zaalima.orchestrator;

import static org.junit.jupiter.api.Assertions.*;

import com.zaalima.orchestrator.grpc.AgentRegistryGrpcService;
import com.zaalima.orchestrator.grpc.GrpcServerLifecycle;
import com.zaalima.orchestrator.grpc.client.AgentRegistryClient;
import com.zaalima.orchestrator.service.AgentRegistryService;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Checks the configuration rules (port, key, heartbeat interval) and one real over-the-network round trip. */
class GrpcServerLifecycleTest {

    private static AgentRegistryGrpcService service() {
        return new AgentRegistryGrpcService(new AgentRegistryService(), 15);
    }

    @Test
    void invalidPortIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new GrpcServerLifecycle(service(), 70000, "k"));
        assertThrows(IllegalArgumentException.class, () -> new GrpcServerLifecycle(service(), -2, "k"));
    }

    @Test
    void invalidHeartbeatIntervalIsRejected() {
        var registry = new AgentRegistryService();
        assertThrows(IllegalArgumentException.class, () -> new AgentRegistryGrpcService(registry, 0));
        assertThrows(IllegalArgumentException.class, () -> new AgentRegistryGrpcService(registry, -5));
    }

    @Test
    void serverIsDisabledWhenPortIsMinusOne() {
        var lifecycle = new GrpcServerLifecycle(service(), -1, "");   // no key needed when disabled
        lifecycle.start();
        assertFalse(lifecycle.isRunning());
    }

    @Test
    void startupFailsWithoutRegistrationKey() {
        assertThrows(IllegalStateException.class, () -> new GrpcServerLifecycle(service(), 0, "").start());
        assertThrows(IllegalStateException.class, () -> new GrpcServerLifecycle(service(), 0, "   ").start());
        assertThrows(IllegalStateException.class, () -> new GrpcServerLifecycle(service(), 0, null).start());
    }

    @Test
    void servesRealRequestsOverTheNetworkAndEnforcesTheKey() {
        var lifecycle = new GrpcServerLifecycle(service(), 0, "network-key");   // 0 = pick a free port
        lifecycle.start();
        try {
            assertTrue(lifecycle.isRunning());
            int port = lifecycle.getPort();

            try (var good = new AgentRegistryClient("localhost", port, "network-key")) {
                var reg = good.register("net-agent", "http://localhost:7001", List.of("x"));
                assertTrue(good.heartbeat(reg.getAgentId()));
                assertEquals(1, good.listAgents().size());
            }
            try (var noKey = new AgentRegistryClient("localhost", port, null)) {
                StatusRuntimeException ex = assertThrows(StatusRuntimeException.class, noKey::listAgents);
                assertEquals(Status.Code.UNAUTHENTICATED, ex.getStatus().getCode());
            }
        } finally {
            lifecycle.stop();
        }
        assertFalse(lifecycle.isRunning());
    }
}
