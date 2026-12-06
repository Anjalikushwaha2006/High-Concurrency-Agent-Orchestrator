
package com.zaalima.orchestrator.model;

import java.util.Map;

public class TaskPayload {

    private String taskId;
    private String taskType;
    private Map<String, Object> payload;

    public TaskPayload() {
    }

    public TaskPayload(
            String taskId,
            String taskType,
            Map<String, Object> payload) {
        this.taskId = taskId;
        this.taskType = taskType;
        this.payload = payload;
    }

    public String getTaskId() {
        return taskId;
    }

    public void setTaskId(String taskId) {
        this.taskId = taskId;
    }

    public String getTaskType() {
        return taskType;
    }

    public void setTaskType(String taskType) {
        this.taskType = taskType;
    }

    public Map<String, Object> getPayload() {
        return payload;
    }

    public void setPayload(Map<String, Object> payload) {
        this.payload = payload;
    }
}
