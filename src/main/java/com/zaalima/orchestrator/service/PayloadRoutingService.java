
package com.zaalima.orchestrator.service;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import com.zaalima.orchestrator.model.Agent;
import com.zaalima.orchestrator.model.TaskPayload;
import com.zaalima.orchestrator.model.TaskRoutingResponse;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

@Service
public class PayloadRoutingService {

    private final NodeLoadBalancerService loadBalancer;
    private final JsonMapper objectMapper;
    private final HttpClient httpClient;

    public PayloadRoutingService(
            NodeLoadBalancerService loadBalancer,
            JsonMapper objectMapper) {

        this.loadBalancer = loadBalancer;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public TaskRoutingResponse routeTask(TaskPayload taskPayload)
            throws IOException, InterruptedException {

        if (taskPayload == null
                || taskPayload.getTaskId() == null
                || taskPayload.getTaskId().isBlank()) {
            throw new IllegalArgumentException(
                    "Task ID cannot be null or blank");
        }

        Agent selectedAgent = loadBalancer.selectAndAcquireNode();

        try {
            String endpoint = selectedAgent.getEndpoint();

            if (endpoint == null || endpoint.isBlank()) {
                throw new IllegalStateException(
                        "Selected agent has no endpoint");
            }

            if (!endpoint.startsWith("http://")
                    && !endpoint.startsWith("https://")) {
                throw new IllegalStateException(
                        "Payload routing currently supports HTTP and HTTPS endpoints only");
            }

            String baseEndpoint = endpoint.endsWith("/")
                    ? endpoint.substring(0, endpoint.length() - 1)
                    : endpoint;

            URI targetUri = URI.create(
                    baseEndpoint + "/api/tasks/execute");

            String requestBody =
                    objectMapper.writeValueAsString(taskPayload);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(targetUri)
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .build();

            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() < 200
                    || response.statusCode() >= 300) {
                throw new IllegalStateException(
                        "Agent returned HTTP status: "
                                + response.statusCode());
            }

            return objectMapper.readValue(
                    response.body(),
                    TaskRoutingResponse.class);

        } finally {
            loadBalancer.releaseNode(selectedAgent.getAgentId());
        }
    }
}
