package com.zaalima.orchestrator.controller;

import com.zaalima.orchestrator.messaging.AgentEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/events")
public class AgentEventController {

    private final AgentEventPublisher publisher;

    public AgentEventController(AgentEventPublisher publisher) {
        this.publisher = publisher;
    }

    @PostMapping("/publish")
    public ResponseEntity<String> publish(
            @RequestBody(required = false) String event) {

        if (event == null || event.isBlank()) {
            return ResponseEntity
                    .status(HttpStatus.BAD_REQUEST)
                    .body("Event must not be empty");
        }

        publisher.publishEvent(event);

        return ResponseEntity.ok("Event published: " + event);
    }
}

