package com.zaalima.orchestrator.service;

import com.zaalima.orchestrator.model.Agent;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Service;

/**
 * The ONE registry of agents. Both front doors use it:
 *   - REST  (AgentController)            -> register(Agent)
 *   - gRPC  (AgentRegistryGrpcService)   -> register(name, endpoint, capabilities)
 * so an agent registered through one is immediately visible through the other.
 *
 * Rules enforced HERE (so REST and gRPC cannot bypass them):
 *   - name is required (1-100 characters), endpoint must be a valid URL, an explicit id is at most 128 characters;
 *   - an id that is already registered is rejected (DuplicateAgentException), never overwritten;
 *   - the registry stores its own private Agent objects and only ever returns COPIES.
 * Lock-free (ConcurrentHashMap), so it never pins a virtual thread.
 */
@Service
public class AgentRegistryService {

    public static final int MAX_NAME_LENGTH = 100;
    public static final int MAX_AGENT_ID_LENGTH = 128;

    private final ConcurrentMap<String, Agent> agents = new ConcurrentHashMap<>();

    /**
     * REST path. Generates an id if none is given; status is always ACTIVE.
     *
     * @throws IllegalArgumentException if name, endpoint or id is invalid
     * @throws DuplicateAgentException  if the id is already registered
     */
    public Agent register(Agent request) {
        if (request == null) {
            throw new IllegalArgumentException("agent is required");
        }
        String name = request.getAgentName() == null ? "" : request.getAgentName().trim();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("agent name is required (1-" + MAX_NAME_LENGTH + " characters)");
        }
        String endpoint = request.getEndpoint() == null ? "" : request.getEndpoint().trim();
        if (!EndpointValidator.isValid(endpoint)) {
            throw new IllegalArgumentException(
                    "endpoint must be a URL such as http://host:7001 (http, https, grpc or grpcs)");
        }
        String id = request.getAgentId() == null ? "" : request.getAgentId().trim();
        if (id.length() > MAX_AGENT_ID_LENGTH) {
            throw new IllegalArgumentException("agent id must be at most " + MAX_AGENT_ID_LENGTH + " characters");
        }
        if (id.isEmpty()) {
            id = UUID.randomUUID().toString();
        }

        // Build a PRIVATE object: later changes to the caller's 'request' cannot reach the stored agent.
        Agent stored = new Agent(id, name, request.getAgentType(), "ACTIVE");
        stored.setEndpoint(endpoint);
        stored.setCapabilities(request.getCapabilities());
        Instant now = Instant.now();
        stored.setRegisteredAt(now);                 // timestamps are always set, never null
        stored.setLastHeartbeat(now);

        if (agents.putIfAbsent(id, stored) != null) {   // atomic: two racing callers cannot both win
            throw new DuplicateAgentException(id);
        }
        return stored.copy();
    }

    /** gRPC path. Always gets a fresh generated id. Same validation as the REST path. */
    public Agent register(String name, String endpoint, Set<String> capabilities) {
        Agent request = new Agent(null, name, "GRPC", null);
        request.setEndpoint(endpoint);
        request.setCapabilities(capabilities);
        return register(request);
    }

    /** True if the id is usable for heartbeat / deregister / lookup. */
    public static boolean isValidAgentId(String agentId) {
        return agentId != null && !agentId.isBlank() && agentId.length() <= MAX_AGENT_ID_LENGTH;
    }

    public Optional<Agent> heartbeat(String agentId) {
        if (agentId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(agents.computeIfPresent(agentId, (id, agent) -> {
            agent.setLastHeartbeat(Instant.now());
            return agent;
        })).map(Agent::copy);
    }

    public boolean deregister(String agentId) {
        return agentId != null && agents.remove(agentId) != null;
    }

    public Optional<Agent> find(String agentId) {
        if (agentId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(agents.get(agentId)).map(Agent::copy);
    }

    /** Copies of all agents. Changing them does not change the registry. */
    public List<Agent> all() {
        return agents.values().stream().map(Agent::copy).toList();
    }

    /** A map of COPIES (not just a copied map), so the stored Agent objects can never be modified from outside. */
    public Map<String, Agent> snapshot() {
        Map<String, Agent> copy = new LinkedHashMap<>();
        agents.forEach((id, agent) -> copy.put(id, agent.copy()));
        return copy;
    }

    public int count() {
        return agents.size();
    }
}
