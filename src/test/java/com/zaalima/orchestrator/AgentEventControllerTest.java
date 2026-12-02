
package com.zaalima.orchestrator;

import com.zaalima.orchestrator.controller.AgentEventController;
import com.zaalima.orchestrator.messaging.AgentEventPublisher;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AgentEventControllerTest {

    @Test
    void shouldPublishValidEvent() {
        AgentEventPublisher publisher = mock(AgentEventPublisher.class);
        AgentEventController controller = new AgentEventController(publisher);

        var response = controller.publish("Agent Started");

        assertEquals(200, response.getStatusCode().value());
        assertEquals("Event published: Agent Started", response.getBody());

        verify(publisher).publishEvent("Agent Started");
    }

    @Test
    void shouldRejectEmptyEvent() {
        AgentEventPublisher publisher = mock(AgentEventPublisher.class);
        AgentEventController controller = new AgentEventController(publisher);

        var response = controller.publish(" ");

        assertEquals(400, response.getStatusCode().value());
        assertEquals("Event must not be empty", response.getBody());

        verifyNoInteractions(publisher);
    }

    @Test
    void shouldRejectNullEvent() {
        AgentEventPublisher publisher = mock(AgentEventPublisher.class);
        AgentEventController controller = new AgentEventController(publisher);

        var response = controller.publish(null);

        assertEquals(400, response.getStatusCode().value());

        verifyNoInteractions(publisher);
    }

    @Test
    void shouldReturn503WhenRedisIsUnavailable() {
        AgentEventPublisher publisher = mock(AgentEventPublisher.class);

        doThrow(new DataAccessResourceFailureException("Redis unavailable"))
                .when(publisher).publishEvent("Agent Started");

        AgentEventController controller = new AgentEventController(publisher);

        var response = controller.publish("Agent Started");

        assertEquals(503, response.getStatusCode().value());
        assertEquals(
                "Redis is currently unavailable. Please try again later.",
                response.getBody()
        );

        verify(publisher).publishEvent("Agent Started");
    }
}
