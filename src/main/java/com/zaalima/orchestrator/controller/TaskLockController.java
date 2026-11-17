package com.zaalima.orchestrator.controller;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.zaalima.orchestrator.lock.RedisLockService;

@RestController
@RequestMapping("/api/tasks")
public class TaskLockController {

    private final RedisLockService locks;
    private final String nodeId;

    public TaskLockController(RedisLockService locks,
                              @Value("${orchestrator.node-id:node-1}") String nodeId) {
        this.locks = locks;
        this.nodeId = nodeId;
    }

    @PostMapping("/{taskId}/process")
    public ResponseEntity<Map<String, String>> process(@PathVariable String taskId,
                                                       @RequestParam(defaultValue = "10") int seconds) {
        Optional<String> result = locks.executeWithLock("task:" + taskId, Duration.ofSeconds(seconds + 5), () -> {
            try {
                Thread.sleep(Duration.ofSeconds(seconds)); // simulate work
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return "processed by " + nodeId;
        });

        return result
                .map(r -> ResponseEntity.ok(Map.of("task", taskId, "result", r)))
                .orElseGet(() -> ResponseEntity.status(409)
                        .body(Map.of("task", taskId, "result", "already being processed by another node")));
    }
}