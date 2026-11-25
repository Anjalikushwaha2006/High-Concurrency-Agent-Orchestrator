
package com.zaalima.orchestrator.messaging;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.redis.connection.Message;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(OutputCaptureExtension.class)
class AgentEventSubscriberTest {

    @Test
    void shouldReceiveAndProcessMessageFromRedis(CapturedOutput output) {
        // Arrange
        Message message = mock(Message.class);
        String event = "Agent Started \u2013 \u092a\u0930\u0940\u0915\u094d\u0937\u0923";
        byte[] body = event.getBytes(StandardCharsets.UTF_8);

        when(message.getBody()).thenReturn(body);

        AgentEventSubscriber subscriber = new AgentEventSubscriber();

        // Act
        subscriber.onMessage(message, null);

        // Assert
        verify(message).getBody();
        assertThat(output)
                .contains("Received Agent Event: " + event);
    }
}
