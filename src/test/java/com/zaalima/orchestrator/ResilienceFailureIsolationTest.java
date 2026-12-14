package com.zaalima.orchestrator;

import com.zaalima.orchestrator.service.ExternalAgentGatewayService;
import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "grpc.server.port=-1",
        "management.health.redis.enabled=false"
})
class ResilienceFailureIsolationTest {

    @MockitoBean
    private RedisMessageListenerContainer redisContainer;

    @Autowired
    private ExternalAgentGatewayService gatewayService;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @Autowired
    private BulkheadRegistry bulkheadRegistry;

    @BeforeEach
    void resetCircuitBreaker() {
        CircuitBreaker cb = circuitBreakerRegistry.circuitBreaker(ExternalAgentGatewayService.INSTANCE_NAME);
        cb.reset();
    }

    @Test
    void testSuccessfulCallReturnsExpectedResult() throws Exception {
        String response = gatewayService
                .invokeExternalAgent("agent-ok", "health-check", false, 20)
                .get(5, TimeUnit.SECONDS);

        assertTrue(response.startsWith("SUCCESS | Agent=agent-ok"));
        assertTrue(response.contains("VirtualThread=true"));
    }

    @Test
    void testCircuitBreakerOpensOnRepeatedFailuresAndTriggersFallback() throws Exception {
        CircuitBreaker cb = circuitBreakerRegistry.circuitBreaker(ExternalAgentGatewayService.INSTANCE_NAME);
        assertEquals(CircuitBreaker.State.CLOSED, cb.getState());

        for (int i = 1; i <= 4; i++) {
            String fallback = gatewayService
                    .invokeExternalAgent("agent-fail-" + i, "task", true, 10)
                    .get(5, TimeUnit.SECONDS);
            assertTrue(fallback.startsWith("FALLBACK | Agent=agent-fail-" + i));
        }

        assertEquals(CircuitBreaker.State.OPEN, cb.getState());

        String openFallback = gatewayService
                .invokeExternalAgent("agent-blocked", "task", false, 10)
                .get(5, TimeUnit.SECONDS);

        assertTrue(openFallback.contains(CallNotPermittedException.class.getSimpleName()));
    }

    @Test
    void testTimeoutTriggersTimeLimiterFallbackAndReleasesBulkheadPermit() throws Exception {
        Bulkhead bh = bulkheadRegistry.bulkhead(ExternalAgentGatewayService.INSTANCE_NAME);
        int maxPermits = bh.getBulkheadConfig().getMaxConcurrentCalls();

        String timeoutResponse = gatewayService
                .invokeExternalAgent("agent-slow", "heavy-task", false, 3500)
                .get(6, TimeUnit.SECONDS);

        assertTrue(timeoutResponse.startsWith("FALLBACK | Agent=agent-slow"));
        assertTrue(timeoutResponse.contains("TimeoutException"));
        assertEquals(maxPermits, bh.getMetrics().getAvailableConcurrentCalls());
    }

    @Test
    void testBulkheadIsolatesExcessConcurrentCalls() throws Exception {
        int maxConcurrent = bulkheadRegistry
                .bulkhead(ExternalAgentGatewayService.INSTANCE_NAME)
                .getBulkheadConfig()
                .getMaxConcurrentCalls();

        CountDownLatch startedLatch = new CountDownLatch(maxConcurrent);
        CountDownLatch releaseLatch = new CountDownLatch(1);

        List<CompletableFuture<String>> saturatingCalls = new ArrayList<>();
        for (int i = 0; i < maxConcurrent; i++) {
            final int id = i;
            saturatingCalls.add(gatewayService.executeProtectedAgentCall(
                    "bulkhead-holder-" + id,
                    "hold",
                    () -> {
                        startedLatch.countDown();
                        try {
                            releaseLatch.await(3, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        return "SUCCESS | Held-" + id;
                    }
            ));
        }

        assertTrue(startedLatch.await(3, TimeUnit.SECONDS));

        String rejectedResponse = gatewayService
                .invokeExternalAgent("agent-overflow", "overflow-task", false, 10)
                .get(3, TimeUnit.SECONDS);

        assertTrue(rejectedResponse.startsWith("FALLBACK | Agent=agent-overflow"));
        assertTrue(rejectedResponse.contains(BulkheadFullException.class.getSimpleName()));

        releaseLatch.countDown();
        for (CompletableFuture<String> future : saturatingCalls) {
            assertTrue(future.get(5, TimeUnit.SECONDS).startsWith("SUCCESS | Held-"));
        }
    }

    @Test
    void testUnexpectedExceptionReleasesPermissionsCleanly() throws Exception {
        Bulkhead bh = bulkheadRegistry.bulkhead(ExternalAgentGatewayService.INSTANCE_NAME);
        int maxPermits = bh.getBulkheadConfig().getMaxConcurrentCalls();

        String fallback = gatewayService.executeProtectedAgentCall(
                "agent-unexpected",
                "bad-task",
                () -> {
                    throw new IllegalStateException("Simulated unexpected runtime failure");
                }
        ).get(5, TimeUnit.SECONDS);

        assertTrue(fallback.startsWith("FALLBACK | Agent=agent-unexpected"));
        assertTrue(fallback.contains("IllegalStateException"));
        assertEquals(maxPermits, bh.getMetrics().getAvailableConcurrentCalls());
    }
}