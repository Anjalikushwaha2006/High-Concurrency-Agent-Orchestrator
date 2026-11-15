
package com.zaalima.orchestrator.messaging;

import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.stereotype.Service;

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

        System.out.println("Published Agent Event: " + event);
    }
}
