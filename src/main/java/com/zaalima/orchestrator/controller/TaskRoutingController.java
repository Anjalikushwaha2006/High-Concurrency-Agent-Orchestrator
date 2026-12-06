
package com.zaalima.orchestrator.controller;

import com.zaalima.orchestrator.model.TaskPayload;
import com.zaalima.orchestrator.model.TaskRoutingResponse;
import com.zaalima.orchestrator.service.PayloadRoutingService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;

@RestController
@RequestMapping("/api/tasks")
public class TaskRoutingController {

    private final PayloadRoutingService payloadRoutingService;

    public TaskRoutingController(
            PayloadRoutingService payloadRoutingService) {
        this.payloadRoutingService = payloadRoutingService;
    }

    @PostMapping("/execute")
    public ResponseEntity<?> executeTask(
            @RequestBody TaskPayload taskPayload) {

        try {
            TaskRoutingResponse response =
                    payloadRoutingService.routeTask(taskPayload);

            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());

        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(e.getMessage());

        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }

            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body("Failed to deliver task to the selected agent");
        }
    }
}
