
package com.zaalima.orchestrator.messaging;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class AgentEventPublisher {

    private final RedisTemplate<String, String> redisTemplate;
    private final ChannelTopic topic;

    public AgentEventPublisher(
            RedisTemplate<String, String> redisTemplate,
            ChannelTopic topic) {
        this.redisTemplate = redisTemplate;
        this.topic = topic;
    }

    public void publishEvent(String event) {
        redisTemplate.convertAndSend(topic.getTopic(), event);

        log.info("Published Agent Event: {}", event);
    }
}
