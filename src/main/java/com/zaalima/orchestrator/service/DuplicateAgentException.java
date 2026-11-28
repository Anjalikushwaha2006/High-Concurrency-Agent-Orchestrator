package com.zaalima.orchestrator.service;

/** Thrown when an agent id is already registered. The existing agent is never overwritten. */
public class DuplicateAgentException extends RuntimeException {

    public DuplicateAgentException(String agentId) {
        super("an agent with id '" + agentId + "' is already registered");
    }
}
