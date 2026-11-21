package com.zaalima.orchestrator.service;

import com.zaalima.orchestrator.model.Agent;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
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
 * Lock-free (ConcurrentHashMap), so it never pins a virtual thread.
 */
@Service
public class AgentRegistryService {

    private final ConcurrentMap<String, Agent> agents = new ConcurrentHashMap<>();

    /** REST path: keeps the original behaviour (generate id if missing, status ACTIVE). */
    public Agent register(Agent agent) {
        if (agent.getAgentId() == null || agent.getAgentId().isBlank()) {
            agent.setAgentId(UUID.randomUUID().toString());
        }
        agent.setStatus("ACTIVE");
        Instant now = Instant.now();
        agent.setRegisteredAt(now);          // timestamps are always set, never null
        agent.setLastHeartbeat(now);
        agents.put(agent.getAgentId(), agent);
        return agent;
    }

    /** gRPC path. */
    public Agent register(String name, String endpoint, Set<String> capabilities) {
        Agent agent = new Agent(UUID.randomUUID().toString(), name, "GRPC", "ACTIVE");
        agent.setEndpoint(endpoint);
        agent.setCapabilities(capabilities);
        return register(agent);
    }

    public Optional<Agent> heartbeat(String agentId) {
        return Optional.ofNullable(agents.computeIfPresent(agentId, (id, agent) -> {
            agent.setLastHeartbeat(Instant.now());
            return agent;
        }));
    }

    public boolean deregister(String agentId) {
        return agents.remove(agentId) != null;
    }

    public Optional<Agent> find(String agentId) {
        return Optional.ofNullable(agents.get(agentId));
    }

    public Collection<Agent> all() {
        return agents.values();
    }

    /** A copy, so callers (e.g. the REST response) can never modify the registry itself. */
    public Map<String, Agent> snapshot() {
        return new LinkedHashMap<>(agents);
    }

    public int count() {
        return agents.size();
    }
}
