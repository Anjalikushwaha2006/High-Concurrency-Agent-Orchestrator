
package com.zaalima.orchestrator.messaging;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;

import static org.mockito.Mockito.*;

class AgentEventPublisherTest {

    @Test
    void shouldPublishEventToRedisChannel() {
        // Arrange
        @SuppressWarnings("unchecked")
        RedisTemplate<String, String> redisTemplate =
                mock(RedisTemplate.class);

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
