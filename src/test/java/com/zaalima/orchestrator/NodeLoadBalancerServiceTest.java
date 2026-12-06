
package com.zaalima.orchestrator;

import com.zaalima.orchestrator.model.Agent;
import com.zaalima.orchestrator.service.AgentRegistryService;
import com.zaalima.orchestrator.service.NodeLoadBalancerService;
import com.zaalima.orchestrator.service.NodeUtilizationTracker;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class NodeLoadBalancerServiceTest {

    private AgentRegistryService registry;
    private NodeUtilizationTracker tracker;
    private NodeLoadBalancerService loadBalancer;

    @BeforeEach
    void setUp() {
        registry = new AgentRegistryService();
        tracker = new NodeUtilizationTracker();
        loadBalancer = new NodeLoadBalancerService(registry, tracker);
    }

    private void registerNode(String id) {
        Agent agent = new Agent(id, id, "WORKER", null);
        agent.setEndpoint("http://localhost:7001");

        registry.register(agent);
    }

    @Test
    void selectsNodeWithLowestUtilization() {
        registerNode("node-1");
        registerNode("node-2");
        registerNode("node-3");

        tracker.increment("node-1");
        tracker.increment("node-1");

        tracker.increment("node-2");

        tracker.increment("node-3");
        tracker.increment("node-3");
        tracker.increment("node-3");

        Agent selected = loadBalancer.selectAndAcquireNode();

        assertEquals("node-2", selected.getAgentId());
        assertEquals(2, tracker.getUtilization("node-1"));
        assertEquals(2, tracker.getUtilization("node-2"));
        assertEquals(3, tracker.getUtilization("node-3"));
    }

    @Test
    void selectsDifferentNodeWhenPreviousNodeBecomesBusier() {
        registerNode("node-1");
        registerNode("node-2");

        Agent first = loadBalancer.selectAndAcquireNode();
        Agent second = loadBalancer.selectAndAcquireNode();

        assertNotEquals(first.getAgentId(), second.getAgentId());

        assertEquals(1, tracker.getUtilization(first.getAgentId()));
        assertEquals(1, tracker.getUtilization(second.getAgentId()));
    }

    @Test
    void throwsExceptionWhenNoNodesAreAvailable() {
        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> loadBalancer.selectAndAcquireNode()
        );

        assertEquals(
                "No available agent nodes found",
                exception.getMessage()
        );
    }

    @Test
    void releasesNodeAfterTaskCompletion() {
        registerNode("node-1");

        Agent selected = loadBalancer.selectAndAcquireNode();

        assertEquals(1,
                loadBalancer.getNodeUtilization(selected.getAgentId()));

        loadBalancer.releaseNode(selected.getAgentId());

        assertEquals(0,
                loadBalancer.getNodeUtilization(selected.getAgentId()));
    }

    @Test
    void utilizationNeverBecomesNegative() {
        registerNode("node-1");

        tracker.decrement("node-1");
        tracker.decrement("node-1");

        assertEquals(0, tracker.getUtilization("node-1"));
    }

    @Test
    void concurrentRequestsAreDistributedAcrossLeastUtilizedNodes()
            throws Exception {

        registerNode("node-1");
        registerNode("node-2");

        int requestCount = 20;

        CountDownLatch start = new CountDownLatch(1);
        List<Future<Agent>> futures = new ArrayList<>();

        try (var executor =
                     Executors.newVirtualThreadPerTaskExecutor()) {

            for (int i = 0; i < requestCount; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return loadBalancer.selectAndAcquireNode();
                }));
            }

            start.countDown();

            for (Future<Agent> future : futures) {
                assertNotNull(future.get(30, TimeUnit.SECONDS));
            }
        }

        assertEquals(10, tracker.getUtilization("node-1"));
        assertEquals(10, tracker.getUtilization("node-2"));
    }

@Test
void skipsInactiveNodes() {
    Agent inactiveNode = new Agent(
            "node-inactive", "node-inactive", "WORKER", "INACTIVE"
    );
    inactiveNode.setEndpoint("http://localhost:7001");

    Agent activeNode = new Agent(
            "node-active", "node-active", "WORKER", "ACTIVE"
    );
    activeNode.setEndpoint("http://localhost:7002");

    AgentRegistryService testRegistry = new AgentRegistryService() {
        @Override
        public List<Agent> all() {
            return List.of(inactiveNode, activeNode);
        }
    };

    NodeLoadBalancerService testBalancer =
            new NodeLoadBalancerService(testRegistry, tracker);

    Agent selected = testBalancer.selectAndAcquireNode();

    assertEquals("node-active", selected.getAgentId());
}

@Test
void skipsActiveNodesWithBlankEndpoints() {
    Agent nodeWithoutEndpoint = new Agent(
            "node-empty", "node-empty", "WORKER", "ACTIVE"
    );
    nodeWithoutEndpoint.setEndpoint("");

    Agent validNode = new Agent(
            "node-valid", "node-valid", "WORKER", "ACTIVE"
    );
    validNode.setEndpoint("http://localhost:7002");

    AgentRegistryService testRegistry = new AgentRegistryService() {
        @Override
        public List<Agent> all() {
            return List.of(nodeWithoutEndpoint, validNode);
        }
    };

    NodeLoadBalancerService testBalancer =
            new NodeLoadBalancerService(testRegistry, tracker);

    Agent selected = testBalancer.selectAndAcquireNode();

    assertEquals("node-valid", selected.getAgentId());
}

}
