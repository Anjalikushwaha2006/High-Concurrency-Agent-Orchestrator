
package com.zaalima.orchestrator.messaging;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Slf4j
@Component
public class AgentEventSubscriber implements MessageListener {

    @Override
    public void onMessage(Message message, byte[] pattern) {
        String event = new String(
                message.getBody(),
                StandardCharsets.UTF_8
        );

        log.info("Received Agent Event: {}", event);
    }
}
