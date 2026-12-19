package com.zaalima.orchestrator.integration;

import com.zaalima.orchestrator.model.Agent;
import com.zaalima.orchestrator.monitoring.ExecutionMonitor;
import com.zaalima.orchestrator.monitoring.ExecutionStats;
import com.zaalima.orchestrator.service.AgentRegistryService;
import com.zaalima.orchestrator.service.NodeUtilizationTracker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Week 3 integration + validation tests. The real application runs on a random port (real Tomcat, real
 * controllers, real registry, real load balancer, real monitoring) and fake worker nodes
 * ({@link StubAgentNode}) play the agents. Requests go over real HTTP, so this exercises the whole path:
 *
 * <pre>HTTP client -> TaskRoutingController -> PayloadRoutingService -> NodeLoadBalancerService -> fake node</pre>
 *
 * Needs Redis running (docker compose up -d), like the other Spring tests.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "grpc.server.port=-1")
class LoadBalancingIntegrationTest {

    private static final Pattern AGENT_ID = Pattern.compile("\"agentId\"\\s*:\\s*\"([^\"]+)\"");

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private AgentRegistryService registry;

    @Autowired
    private NodeUtilizationTracker tracker;

    @Autowired
    private ExecutionMonitor monitor;

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private final List<StubAgentNode> nodes = new ArrayList<>();
    private final List<String> registeredIds = new ArrayList<>();

    @BeforeEach
    void resetMonitor() {
        monitor.reset();
    }

    @AfterEach
    void cleanUp() {
        for (StubAgentNode node : nodes) {
            node.close();
        }
        nodes.clear();
        for (String id : registeredIds) {
            registry.deregister(id);
            tracker.remove(id);
        }
        registeredIds.clear();
    }

    // ---------- helpers ----------

    private StubAgentNode startNode(String id, int responseStatus, long workMillis) throws Exception {
        StubAgentNode node = new StubAgentNode(id, responseStatus, workMillis);
        nodes.add(node);
        register(id, node.endpoint());
        return node;
    }

    private void register(String id, String endpoint) {
        Agent agent = new Agent(id, id, "WORKER", null);
        agent.setEndpoint(endpoint);
        registry.register(agent);
        registeredIds.add(id);
    }

    private HttpResponse<String> postTask(String json) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/tasks/execute"))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postTask(int n) throws Exception {
        return postTask("{\"taskId\":\"task-" + n + "\",\"taskType\":\"demo\",\"payload\":{\"n\":" + n + "}}");
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    /** Waits (up to 5 seconds) until a node shows 0 running tasks. */
    private void awaitIdle(String agentId) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (tracker.getUtilization(agentId) != 0 && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
    }

    /** The monitor is updated by a servlet filter, so give it a moment to record the last responses. */
    private void awaitTotal(long expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (monitor.snapshot().total() < expected && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }
    }

    // ---------- tests ----------

    @Test
    void thousandConcurrentRequestsAreAllServedAndSpreadAcrossNodes() throws Exception {
        for (int i = 1; i <= 4; i++) {
            startNode("it-node-" + i, 200, 30);
        }
        int requests = 1_000;

        ConcurrentMap<String, AtomicInteger> servedBy = new ConcurrentHashMap<>();
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger failed = new AtomicInteger();
        AtomicReference<String> firstFailure = new AtomicReference<>();

        long started = System.nanoTime();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                int n = i;
                futures.add(pool.submit(() -> {
                    try {
                        HttpResponse<String> response = postTask(n);
                        Matcher m = AGENT_ID.matcher(response.body());
                        if (response.statusCode() == 200 && m.find()) {
                            servedBy.computeIfAbsent(m.group(1), k -> new AtomicInteger()).incrementAndGet();
                            succeeded.incrementAndGet();
                        } else {
                            failed.incrementAndGet();
                            firstFailure.compareAndSet(null, response.statusCode() + " " + response.body());
                        }
                    } catch (Exception e) {
                        failed.incrementAndGet();
                        firstFailure.compareAndSet(null, e.toString());
                    }
                    return null;
                }));
            }
            for (Future<?> f : futures) {
                f.get(90, TimeUnit.SECONDS);
            }
        }
        long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        System.out.println("INTEGRATION REPORT: " + requests + " concurrent requests over 4 nodes took "
                + millis + " ms, served per node = " + servedBy);

        // 1. nothing lost, nothing failed
        assertEquals(0, failed.get(), "first failure: " + firstFailure.get());
        assertEquals(requests, succeeded.get());

        // 2. every request was served exactly once, as counted by the nodes themselves
        int served = 0;
        for (StubAgentNode node : nodes) {
            served += node.hits();
        }
        assertEquals(requests, served);

        // 3. the load was spread: every node got a real share (fair share is 25%; we require at least 10%)
        for (StubAgentNode node : nodes) {
            assertTrue(node.hits() >= requests / 10,
                    node.agentId() + " only served " + node.hits() + " of " + requests);
        }
        // ... and requests really ran in parallel on the nodes
        int peak = nodes.stream().mapToInt(StubAgentNode::peakRunning).max().orElse(0);
        assertTrue(peak > 1, "nodes never ran more than one task at a time");

        // 4. every node is released again (utilization back to 0)
        for (StubAgentNode node : nodes) {
            awaitIdle(node.agentId());
            assertEquals(0, tracker.getUtilization(node.agentId()), node.agentId() + " was not released");
        }

        // 5. monitoring saw every request, none failed
        awaitTotal(requests);
        ExecutionStats stats = monitor.snapshot();
        assertEquals(requests, stats.total());
        assertEquals(requests, stats.succeeded());
        assertEquals(0, stats.failed());
        assertEquals(0, stats.inFlight());
        assertTrue(stats.peakInFlight() > 1, "monitor never saw concurrent requests");

        // 6. the monitoring endpoint reports the nodes and the totals
        HttpResponse<String> summary = get("/api/monitoring/summary");
        assertEquals(200, summary.statusCode());
        for (StubAgentNode node : nodes) {
            assertTrue(summary.body().contains(node.agentId()), "summary is missing " + node.agentId());
        }
        assertTrue(summary.body().contains("\"activeNodes\":4"), summary.body());
        assertEquals(200, get("/api/monitoring/nodes").statusCode());
    }

    @Test
    void aFailingNodeReturns503AndIsStillReleased() throws Exception {
        startNode("it-failing-node", 500, 10);

        HttpResponse<String> response = postTask(1);

        assertEquals(503, response.statusCode());
        assertTrue(response.body().contains("500"), response.body());
        awaitIdle("it-failing-node");
        assertEquals(0, tracker.getUtilization("it-failing-node"));
        awaitTotal(1);
        ExecutionStats stats = monitor.snapshot();
        assertEquals(1, stats.total());
        assertEquals(1, stats.serverErrors());
    }

    @Test
    void noNodesAvailableReturns503() throws Exception {
        HttpResponse<String> response = postTask(1);

        assertEquals(503, response.statusCode());
        assertTrue(response.body().contains("No available agent nodes"), response.body());
    }

    @Test
    void badPayloadReturns400AndNeverTouchesANode() throws Exception {
        StubAgentNode node = startNode("it-node-bad-payload", 200, 10);

        HttpResponse<String> response = postTask("{\"taskType\":\"demo\"}");

        assertEquals(400, response.statusCode());
        assertEquals(0, node.hits());
        assertEquals(0, tracker.getUtilization("it-node-bad-payload"));
        awaitTotal(1);
        assertEquals(1, monitor.snapshot().clientErrors());
    }

    @Test
    void grpcOnlyAgentsAreNeverChosenForPayloadRouting() throws Exception {
        // A gRPC agent has no HTTP endpoint, so the router cannot deliver a payload to it.
        // The balancer must skip it, otherwise some tasks would be sent to a node that can never serve them.
        register("it-grpc-agent", "grpc://127.0.0.1:50051");
        StubAgentNode httpNode = startNode("it-http-node", 200, 5);

        for (int i = 0; i < 20; i++) {
            HttpResponse<String> response = postTask(i);
            assertEquals(200, response.statusCode(), "request " + i + " failed: " + response.body());
            Matcher m = AGENT_ID.matcher(response.body());
            assertTrue(m.find());
            assertEquals("it-http-node", m.group(1));
        }
        assertEquals(20, httpNode.hits());
        assertEquals(0, tracker.getUtilization("it-grpc-agent"));
    }

    @Test
    void aNodeThatDeregistersIsNoLongerUsed() throws Exception {
        startNode("it-leaving-node", 200, 5);
        startNode("it-staying-node", 200, 5);
        assertEquals(200, postTask(1).statusCode());

        registry.deregister("it-leaving-node");
        tracker.remove("it-leaving-node");

        for (int i = 0; i < 10; i++) {
            HttpResponse<String> response = postTask(i);
            assertEquals(200, response.statusCode());
            Matcher m = AGENT_ID.matcher(response.body());
            assertTrue(m.find());
            assertEquals("it-staying-node", m.group(1));
        }
        assertNull(registry.find("it-leaving-node").orElse(null));
    }
}
