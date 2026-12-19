package com.zaalima.orchestrator.integration;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A tiny fake worker node for integration tests. It listens on a free port, accepts
 * POST /api/tasks/execute (exactly what PayloadRoutingService sends), waits a little to simulate work and
 * answers with the given HTTP status. It records how many tasks it served and the most it ever ran at once.
 */
final class StubAgentNode implements AutoCloseable {

    private static final Pattern TASK_ID = Pattern.compile("\"taskId\"\\s*:\\s*\"([^\"]*)\"");

    private final String agentId;
    private final HttpServer server;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final AtomicInteger hits = new AtomicInteger();
    private final AtomicInteger running = new AtomicInteger();
    private final AtomicInteger peakRunning = new AtomicInteger();

    StubAgentNode(String agentId, int responseStatus, long workMillis) throws IOException {
        this.agentId = agentId;
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 1024);
        this.server.setExecutor(executor);
        this.server.createContext("/api/tasks/execute", exchange -> {
            try {
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                Matcher m = TASK_ID.matcher(body);
                String taskId = m.find() ? m.group(1) : "unknown";

                int now = running.incrementAndGet();
                peakRunning.accumulateAndGet(now, Math::max);
                try {
                    Thread.sleep(workMillis);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    running.decrementAndGet();
                }
                hits.incrementAndGet();

                String json = responseStatus == 200
                        ? "{\"taskId\":\"" + taskId + "\",\"agentId\":\"" + agentId
                                + "\",\"status\":\"COMPLETED\",\"result\":\"ok\"}"
                        : "{\"error\":\"simulated node failure\"}";
                byte[] out = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(responseStatus, out.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(out);
                }
            } finally {
                exchange.close();
            }
        });
        this.server.start();
    }

    String agentId() {
        return agentId;
    }

    int port() {
        return server.getAddress().getPort();
    }

    String endpoint() {
        return "http://127.0.0.1:" + port();
    }

    /** Tasks this node finished. */
    int hits() {
        return hits.get();
    }

    /** The most tasks this node ever ran at the same moment. */
    int peakRunning() {
        return peakRunning.get();
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }
}
