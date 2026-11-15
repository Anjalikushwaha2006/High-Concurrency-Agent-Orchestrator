
package com.zaalima.orchestrator;

import com.zaalima.orchestrator.messaging.AgentEventPublisher;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/events")
public class AgentEventController {

    private final AgentEventPublisher publisher;

    public AgentEventController(AgentEventPublisher publisher) {
        this.publisher = publisher;
    }

    @PostMapping("/publish")
    public String publish(@RequestBody String event) {
        publisher.publishEvent(event);
        return "Event published: " + event;
    }
}
