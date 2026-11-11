
package com.zaalima.orchestrator.controller;

import com.zaalima.orchestrator.model.Agent;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@RestController
@RequestMapping("/api/agents")
public class AgentController {

    private final Map<String, Agent> agents = new ConcurrentHashMap<>();

    @PostMapping("/register")
    public Agent registerAgent(@RequestBody Agent agent) {

        if (agent.getAgentId() == null || agent.getAgentId().isBlank()) {
            agent.setAgentId(UUID.randomUUID().toString());
        }

        agent.setStatus("ACTIVE");
        agents.put(agent.getAgentId(), agent);

        return agent;
    }

    @GetMapping
    public Map<String, Agent> getAllAgents() {
        return agents;
    }
}

