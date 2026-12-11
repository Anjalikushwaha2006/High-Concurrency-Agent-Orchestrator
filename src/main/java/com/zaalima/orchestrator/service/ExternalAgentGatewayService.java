package com.zaalima.orchestrator.service;

import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Service
public class ExternalAgentGatewayService {

    private static final Logger logger = LoggerFactory.getLogger(ExternalAgentGatewayService.class);
    public static final String INSTANCE_NAME = "externalAgentApi";

    private final ExecutorService agentExecutor;
    private final CircuitBreaker circuitBreaker;
    private final Bulkhead bulkhead;
    private final TimeLimiter timeLimiter;
    private final ScheduledExecutorService timeoutScheduler = Executors.newScheduledThreadPool(2);

    public ExternalAgentGatewayService(
            ExecutorService agentExecutor,
            CircuitBreakerRegistry circuitBreakerRegistry,
            BulkheadRegistry bulkheadRegistry,
            TimeLimiterRegistry timeLimiterRegistry
    ) {
        this.agentExecutor = agentExecutor;
        this.circuitBreaker = circuitBreakerRegistry.circuitBreaker(INSTANCE_NAME);
        this.bulkhead = bulkheadRegistry.bulkhead(INSTANCE_NAME);
        this.timeLimiter = timeLimiterRegistry.timeLimiter(INSTANCE_NAME);
    }

    public CompletableFuture<String> executeProtectedAgentCall(
            String agentId,
            String payload,
            Supplier<String> remoteCallSupplier
    ) {
        try {
            if (!circuitBreaker.tryAcquirePermission()) {
                return fallbackAgentCall(agentId, payload, remoteCallSupplier,
                        CallNotPermittedException.createCallNotPermittedException(circuitBreaker));
            }

            if (!bulkhead.tryAcquirePermission()) {
                circuitBreaker.releasePermission();
                return fallbackAgentCall(agentId, payload, remoteCallSupplier,
                        BulkheadFullException.createBulkheadFullException(bulkhead));
            }

            final long startNanos = System.nanoTime();
            CompletableFuture<String> future = CompletableFuture.supplyAsync(() -> {
                logger.debug("Executing protected external call for agent={} on virtualThread={}",
                        agentId, Thread.currentThread().isVirtual());
                return remoteCallSupplier.get();
            }, agentExecutor);

            CompletableFuture<String> timeBounded = timeLimiter.executeCompletionStage(
                    timeoutScheduler,
                    () -> future
            ).toCompletableFuture();

            return timeBounded.handle((result, err) -> {
                long durationNanos = System.nanoTime() - startNanos;
                bulkhead.onComplete();
                if (err != null) {
                    Throwable cause = (err instanceof CompletionException && err.getCause() != null)
                            ? err.getCause() : err;
                    circuitBreaker.onError(durationNanos, TimeUnit.NANOSECONDS, cause);
                    return fallbackAgentCall(agentId, payload, remoteCallSupplier, cause).join();
                }
                circuitBreaker.onSuccess(durationNanos, TimeUnit.NANOSECONDS);
                return result;
            });
        } catch (Throwable t) {
            return fallbackAgentCall(agentId, payload, remoteCallSupplier, t);
        }
    }

    public CompletableFuture<String> invokeExternalAgent(String agentId, String payload, boolean simulateFailure, long delayMs) {
        return executeProtectedAgentCall(agentId, payload, () -> {
            if (delayMs > 0) {
                try {
                    Thread.sleep(delayMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("External agent call interrupted", e);
                }
            }
            if (simulateFailure) {
                throw new RuntimeException("Downstream third-party agent API error for agent: " + agentId);
            }
            return "SUCCESS | Agent=" + agentId + " | Payload=" + payload + " | VirtualThread=" + Thread.currentThread().isVirtual();
        });
    }

    public CompletableFuture<String> fallbackAgentCall(
            String agentId,
            String payload,
            Supplier<String> remoteCallSupplier,
            Throwable throwable
    ) {
        logger.warn("Resilience4j fallback triggered for agent={} due to {}: {}",
                agentId, throwable.getClass().getSimpleName(), throwable.getMessage());
        String fallbackResponse = "FALLBACK | Agent=" + agentId
                + " | Reason=" + throwable.getClass().getSimpleName()
                + " (" + throwable.getMessage() + ")";
        return CompletableFuture.completedFuture(fallbackResponse);
    }
}