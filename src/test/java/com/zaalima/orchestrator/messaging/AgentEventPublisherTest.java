
package com.zaalima.orchestrator.messaging;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;

import static org.mockito.Mockito.*;

class AgentEventPublisherTest {

    @Test
    void shouldPublishEventToRedisChannel() {
        // Arrange
        StringRedisTemplate redisTemplate =
                mock(StringRedisTemplate.class);

        ChannelTopic topic = new ChannelTopic("agent-events");

        AgentEventPublisher publisher =
                new AgentEventPublisher(redisTemplate, topic);

        String event = "Agent Started";

        // Act
        publisher.publishEvent(event);

        // Assert
        verify(redisTemplate).convertAndSend("agent-events", event);
    }
}
