package com.zaalima.orchestrator.controller;

import com.zaalima.orchestrator.model.Agent;
import com.zaalima.orchestrator.service.AgentRegistryService;
import com.zaalima.orchestrator.service.DuplicateAgentException;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** REST front door. It has no data of its own: everything lives in the shared AgentRegistryService. */
@RestController
@RequestMapping("/api/agents")
public class AgentController {

    private final AgentRegistryService registry;

    public AgentController(AgentRegistryService registry) {
        this.registry = registry;
    }

    /** 400 if name/endpoint/id is invalid, 409 if the agent id is already registered. */
    @PostMapping("/register")
    public Agent registerAgent(@RequestBody Agent agent) {
        try {
            return registry.register(agent);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (DuplicateAgentException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
        }
    }

    @GetMapping
    public Map<String, Agent> getAllAgents() {
        return registry.snapshot();
    }
}
