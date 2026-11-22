
package com.zaalima.orchestrator.config;

import com.zaalima.orchestrator.messaging.AgentEventSubscriber;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

@Configuration
public class RedisConfig {

    @Value("${app.redis.channel}")
    private String redisChannel;

    @Bean
    public ChannelTopic topic() {
        return new ChannelTopic(redisChannel);
    }

    @Bean
    public RedisMessageListenerContainer redisContainer(
            RedisConnectionFactory connectionFactory,
            AgentEventSubscriber subscriber,
            ChannelTopic topic) {

        RedisMessageListenerContainer container =
                new RedisMessageListenerContainer();

        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(subscriber, topic);

        return container;
    }
}
