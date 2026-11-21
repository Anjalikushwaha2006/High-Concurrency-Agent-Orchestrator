package com.zaalima.orchestrator.model;

import java.time.Instant;
import java.util.Set;

/**
 * An agent known to the orchestrator.
 * The first four fields are the original REST model; endpoint, capabilities and the two
 * timestamps were added so the gRPC and REST front doors can share ONE registry.
 */
public class Agent {
    private String agentId;
    private String agentName;
    private String agentType;
    private String status;

    private volatile String endpoint = "";
    private volatile Set<String> capabilities = Set.of();
    private volatile Instant registeredAt;
    private volatile Instant lastHeartbeat;

    public Agent() {
    }

    public Agent(String agentId, String agentName,
                 String agentType, String status) {
        this.agentId = agentId;
        this.agentName = agentName;
        this.agentType = agentType;
        this.status = status;
    }

    public String getAgentId() {
        return agentId;
    }

    public void setAgentId(String agentId) {
        this.agentId = agentId;
    }

    public String getAgentName() {
        return agentName;
    }

    public void setAgentName(String agentName) {
        this.agentName = agentName;
    }

    public String getAgentType() {
        return agentType;
    }

    public void setAgentType(String agentType) {
        this.agentType = agentType;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint == null ? "" : endpoint;
    }

    public Set<String> getCapabilities() {
        return capabilities;
    }

    public void setCapabilities(Set<String> capabilities) {
        this.capabilities = capabilities == null ? Set.of() : Set.copyOf(capabilities);
    }

    public Instant getRegisteredAt() {
        return registeredAt;
    }

    public void setRegisteredAt(Instant registeredAt) {
        this.registeredAt = registeredAt;
    }

    public Instant getLastHeartbeat() {
        return lastHeartbeat;
    }

    public void setLastHeartbeat(Instant lastHeartbeat) {
        this.lastHeartbeat = lastHeartbeat;
    }
}
