
package com.zaalima.orchestrator.messaging;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.Message;

import static org.mockito.Mockito.*;

class AgentEventSubscriberTest {

    @Test
    void shouldReceiveMessageFromRedis() {
        // Arrange
        Message message = mock(Message.class);
        byte[] body = "Agent Started".getBytes();

        when(message.getBody()).thenReturn(body);

        AgentEventSubscriber subscriber = new AgentEventSubscriber();

        // Act
        subscriber.onMessage(message, null);

        // Assert
        verify(message).getBody();
    }
}
