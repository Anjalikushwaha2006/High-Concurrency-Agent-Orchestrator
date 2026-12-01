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
 
    /** Allowed range for the simulated work time. Keeps a request from holding a lock for ages. */
    static final int MIN_SECONDS = 1;
    static final int MAX_SECONDS = 60;
 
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
        if (seconds < MIN_SECONDS || seconds > MAX_SECONDS) {
            return ResponseEntity.badRequest().body(Map.of(
                    "task", taskId,
                    "error", "seconds must be between " + MIN_SECONDS + " and " + MAX_SECONDS));
        }
 
        Optional<String> result;
        try {
            result = locks.executeWithLock("task:" + taskId, Duration.ofSeconds(seconds + 5L),
                    () -> doWork(seconds));
        } catch (WorkInterruptedException e) {
            // The work did NOT finish, so never report success. The lock has already been released.
            return ResponseEntity.status(500).body(Map.of(
                    "task", taskId,
                    "error", "processing was interrupted before it finished"));
        }
 
        return result
                .map(r -> ResponseEntity.ok(Map.of("task", taskId, "result", r)))
                .orElseGet(() -> ResponseEntity.status(409)
                        .body(Map.of("task", taskId, "result", "already being processed by another node")));
    }
 
    private String doWork(int seconds) {
        try {
            Thread.sleep(Duration.ofSeconds(seconds)); // simulate work
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();        // keep the interrupt visible to callers
            throw new WorkInterruptedException();
        }
        return "processed by " + nodeId;
    }
 
    private static final class WorkInterruptedException extends RuntimeException {
        WorkInterruptedException() {
            super("interrupted", null, false, false);
        }
    }
}
