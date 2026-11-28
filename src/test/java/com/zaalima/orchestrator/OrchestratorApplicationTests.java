package com.zaalima.orchestrator;

import com.zaalima.orchestrator.service.AgentTaskService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Duration;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = "grpc.server.port=-1")
class OrchestratorApplicationTests {

    private static final Logger logger =
            Logger.getLogger(OrchestratorApplicationTests.class.getName());

    @Autowired
    private AgentTaskService agentTaskService;

    @Test
    void contextLoads() {
    }

    @Test
    void shouldExecute10000AgentsUsingVirtualThreads() {

        List<String> results = assertTimeout(
                Duration.ofSeconds(30),
                () -> agentTaskService.executeAgents(10000)
        );

        assertEquals(10000, results.size());

        for (String result : results) {
            assertTrue(result.contains("Virtual Thread: true"));
        }

        logger.info(
                "Successfully executed 10000 agents using virtual threads!"
        );
    }

    @Test
    void shouldRejectZeroAgents() {
        assertThrows(
                IllegalArgumentException.class,
                () -> agentTaskService.executeAgents(0)
        );
    }

    @Test
    void shouldRejectMoreThan10000Agents() {
        assertThrows(
                IllegalArgumentException.class,
                () -> agentTaskService.executeAgents(10001)
        );
    }
}
