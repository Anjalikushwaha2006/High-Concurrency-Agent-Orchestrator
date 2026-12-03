
package com.zaalima.orchestrator.model;

public class TaskRoutingResponse {

    private String taskId;
    private String agentId;
    private String status;
    private String result;

    public TaskRoutingResponse() {
    }

    public TaskRoutingResponse(
            String taskId,
            String agentId,
            String status,
            String result) {
        this.taskId = taskId;
        this.agentId = agentId;
        this.status = status;
        this.result = result;
    }

    public String getTaskId() {
        return taskId;
    }

    public void setTaskId(String taskId) {
        this.taskId = taskId;
    }

    public String getAgentId() {
        return agentId;
    }

    public void setAgentId(String agentId) {
        this.agentId = agentId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getResult() {
        return result;
    }

    public void setResult(String result) {
        this.result = result;
    }
}