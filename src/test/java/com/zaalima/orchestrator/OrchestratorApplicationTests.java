
package com.zaalima.orchestrator;

import com.zaalima.orchestrator.service.AgentTaskService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class OrchestratorApplicationTests {

    @Autowired
    private AgentTaskService agentTaskService;

    @Test
    void contextLoads() {
    }

    @Test
    void shouldExecute100AgentsUsingVirtualThreads() {

        List<String> results = agentTaskService.executeAgents(100);

        assertEquals(100, results.size());

        for (String result : results) {
            assertTrue(result.contains("Virtual Thread: true"));
        }

        System.out.println(
                "Successfully executed 100 agents using virtual threads!"
        );
    }
}
