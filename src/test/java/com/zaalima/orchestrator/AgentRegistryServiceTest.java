package com.zaalima.orchestrator;

import static org.junit.jupiter.api.Assertions.*;

import com.zaalima.orchestrator.model.Agent;
import com.zaalima.orchestrator.service.AgentRegistryService;
import com.zaalima.orchestrator.service.DuplicateAgentException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class AgentRegistryServiceTest {

    private final AgentRegistryService registry = new AgentRegistryService();

    private static Agent request(String id, String name, String endpoint) {
        Agent a = new Agent(id, name, "type", null);
        a.setEndpoint(endpoint);
        return a;
    }

    @Test
    void validRegistrationGetsIdStatusAndTimestamps() {
        Agent a = registry.register(request(null, "  my-agent  ", " http://localhost:7001 "));
        assertFalse(a.getAgentId().isBlank());
        assertEquals("my-agent", a.getAgentName());                 // trimmed
        assertEquals("http://localhost:7001", a.getEndpoint());     // trimmed
        assertEquals("ACTIVE", a.getStatus());
        assertNotNull(a.getRegisteredAt());
        assertNotNull(a.getLastHeartbeat());
    }

    @Test
    void explicitIdIsKept() {
        assertEquals("agent-7", registry.register(request("agent-7", "a", "http://h:1")).getAgentId());
    }

    @Test
    void registerRejectsNullAgentAndBadFields() {
        assertThrows(IllegalArgumentException.class, () -> registry.register((Agent) null));
        assertThrows(IllegalArgumentException.class, () -> registry.register(request(null, null, "http://h:1")));
        assertThrows(IllegalArgumentException.class, () -> registry.register(request(null, "", "http://h:1")));
        assertThrows(IllegalArgumentException.class, () -> registry.register(request(null, "  ", "http://h:1")));
        assertThrows(IllegalArgumentException.class, () -> registry.register(request(null, "n".repeat(101), "http://h:1")));
        assertThrows(IllegalArgumentException.class, () -> registry.register(request(null, "a", null)));
        assertThrows(IllegalArgumentException.class, () -> registry.register(request(null, "a", "")));
        assertThrows(IllegalArgumentException.class, () -> registry.register(request(null, "a", "nope")));
        assertThrows(IllegalArgumentException.class, () -> registry.register(request(null, "a", "ftp://h")));
        assertThrows(IllegalArgumentException.class, () -> registry.register(request("i".repeat(129), "a", "http://h:1")));
        assertEquals(0, registry.count());
    }

    @Test
    void grpcStyleRegistrationUsesTheSameRules() {
        assertThrows(IllegalArgumentException.class, () -> registry.register("", "http://h:1", Set.of()));
        assertThrows(IllegalArgumentException.class, () -> registry.register("a", "nope", Set.of()));
        assertThrows(IllegalArgumentException.class, () -> registry.register(null, "http://h:1", Set.of()));
        Agent a = registry.register("a", "http://h:1", Set.of("x"));
        assertEquals("GRPC", a.getAgentType());
        assertEquals(Set.of("x"), a.getCapabilities());
        assertNotEquals(a.getAgentId(), registry.register("a", "http://h:1", Set.of()).getAgentId());
    }

    @Test
    void duplicateIdIsRejectedAndOriginalIsKept() {
        registry.register(request("dup", "first", "http://first:1"));
        assertThrows(DuplicateAgentException.class, () -> registry.register(request("dup", "second", "http://second:1")));
        assertEquals(1, registry.count());
        Agent stored = registry.find("dup").orElseThrow();
        assertEquals("first", stored.getAgentName());
        assertEquals("http://first:1", stored.getEndpoint());
    }

    @Test
    void racingDuplicateRegistrationsHaveExactlyOneWinner() throws Exception {
        int callers = 50;
        AtomicInteger winners = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < callers; i++) {
                final int n = i;
                futures.add(executor.submit(() -> {
                    start.await();
                    try {
                        registry.register(request("same-id", "agent-" + n, "http://h:1"));
                        winners.incrementAndGet();
                    } catch (DuplicateAgentException e) {
                        rejected.incrementAndGet();
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> f : futures) {
                f.get(30, TimeUnit.SECONDS);          // surfaces any unexpected exception from a thread
            }
        }
        assertEquals(callers, futures.size());
        assertEquals(1, winners.get());
        assertEquals(callers - 1, rejected.get());
        assertEquals(1, registry.count());
    }

    @Test
    void everyAccessorReturnsCopies() {
        registry.register(request("a1", "name", "http://h:1"));
        Agent fromFind = registry.find("a1").orElseThrow();
        fromFind.setAgentName("changed");
        assertEquals("name", registry.find("a1").orElseThrow().getAgentName());

        registry.all().get(0).setAgentName("changed");
        registry.snapshot().get("a1").setAgentName("changed");
        registry.heartbeat("a1").orElseThrow().setAgentName("changed");
        assertEquals("name", registry.find("a1").orElseThrow().getAgentName());

        assertThrows(UnsupportedOperationException.class, () -> registry.all().clear());   // the list itself is immutable
    }

    @Test
    void heartbeatMovesTheTimeForwardForKnownAgentsOnly() throws Exception {
        registry.register(request("a1", "name", "http://h:1"));
        var before = registry.find("a1").orElseThrow().getLastHeartbeat();
        Thread.sleep(5);
        assertTrue(registry.heartbeat("a1").orElseThrow().getLastHeartbeat().isAfter(before));
        assertTrue(registry.heartbeat("unknown").isEmpty());
        assertTrue(registry.heartbeat(null).isEmpty());
    }

    @Test
    void deregisterAndFindHandleNullAndUnknownIds() {
        assertFalse(registry.deregister(null));
        assertFalse(registry.deregister("unknown"));
        assertTrue(registry.find(null).isEmpty());
        registry.register(request("a1", "name", "http://h:1"));
        assertTrue(registry.deregister("a1"));
        assertFalse(registry.deregister("a1"));
    }

    @Test
    void agentIdValidityRule() {
        assertTrue(AgentRegistryService.isValidAgentId("a"));
        assertTrue(AgentRegistryService.isValidAgentId("a".repeat(128)));
        assertFalse(AgentRegistryService.isValidAgentId("a".repeat(129)));
        assertFalse(AgentRegistryService.isValidAgentId(""));
        assertFalse(AgentRegistryService.isValidAgentId("   "));
        assertFalse(AgentRegistryService.isValidAgentId(null));
    }

    @Test
    void nullCapabilityEntriesAreDropped() {
        Agent a = request(null, "a", "http://h:1");
        Set<String> withNull = new java.util.HashSet<>();
        withNull.add("ok");
        withNull.add(null);
        a.setCapabilities(withNull);
        assertEquals(Set.of("ok"), registry.register(a).getCapabilities());
    }
}
