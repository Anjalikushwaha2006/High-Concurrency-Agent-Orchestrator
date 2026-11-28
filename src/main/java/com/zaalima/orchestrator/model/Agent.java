package com.zaalima.orchestrator.model;

public class Agent {
    private String agentId;
    private String agentName;
    private String agentType;
    private String status;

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
    
}
