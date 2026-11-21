package com.zaalima.orchestrator;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "grpc.server.port=-1")
class OrchestratorApplicationTests {

	@Test
	void contextLoads() {
	}

}
