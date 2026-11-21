package com.zaalima.orchestrator.controller;

import com.zaalima.orchestrator.model.Agent;
import com.zaalima.orchestrator.service.AgentRegistryService;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST front door. It has no data of its own: everything lives in the shared AgentRegistryService. */
@RestController
@RequestMapping("/api/agents")
public class AgentController {

    private final AgentRegistryService registry;

    public AgentController(AgentRegistryService registry) {
        this.registry = registry;
    }

    @PostMapping("/register")
    public Agent registerAgent(@RequestBody Agent agent) {
        return registry.register(agent);
    }

    @GetMapping
    public Map<String, Agent> getAllAgents() {
        return registry.snapshot();
    }
}
