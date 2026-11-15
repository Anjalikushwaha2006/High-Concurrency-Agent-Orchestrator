
package com.zaalima.orchestrator.messaging;

import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;

@Component
public class AgentEventSubscriber implements MessageListener {

    @Override
    public void onMessage(Message message, byte[] pattern) {
        String event = new String(message.getBody());

        System.out.println("Received Agent Event: " + event);
    }
}
