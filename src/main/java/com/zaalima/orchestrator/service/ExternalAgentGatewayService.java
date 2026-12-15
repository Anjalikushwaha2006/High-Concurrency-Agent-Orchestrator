package com.zaalima.orchestrator.service;

import io.github.resilience4j.bulkhead.Bulkhead;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.timelimiter.TimeLimiter;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

@Service
public class ExternalAgentGatewayService {

    private static final Logger log = LoggerFactory.getLogger(ExternalAgentGatewayService.class);
    public static final String INSTANCE_NAME = "externalAgentApi";

    private final CircuitBreaker circuitBreaker;
    private final Bulkhead bulkhead;
    private final TimeLimiter timeLimiter;
    private final ScheduledExecutorService timeoutScheduler;

    public ExternalAgentGatewayService(
            CircuitBreakerRegistry circuitBreakerRegistry,
            BulkheadRegistry bulkheadRegistry,
            TimeLimiterRegistry timeLimiterRegistry
    ) {
        this.circuitBreaker = circuitBreakerRegistry.circuitBreaker(INSTANCE_NAME);
        this.bulkhead = bulkheadRegistry.bulkhead(INSTANCE_NAME);
        this.timeLimiter = timeLimiterRegistry.timeLimiter(INSTANCE_NAME);
        this.timeoutScheduler = Executors.newScheduledThreadPool(2, r -> {
            Thread t = new Thread(r, "resilience-timelimiter-scheduler");
            t.setDaemon(true);
            return t;
        });
    }

    public CompletableFuture<String> invokeExternalAgent(
            String agentId,
            String taskPayload,
            boolean simulateFailure,
            long simulatedLatencyMs
    ) {
        return executeProtectedAgentCall(agentId, taskPayload, () -> {
            if (simulatedLatencyMs > 0) {
                try {
                    Thread.sleep(simulatedLatencyMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("Agent call interrupted", e);
                }
            }
            if (simulateFailure) {
                throw new RuntimeException("Downstream third-party agent API error for agent: " + agentId);
            }
            return String.format(
                    "SUCCESS | Agent=%s | Payload=%s | VirtualThread=%s | Timestamp=%s",
                    agentId,
                    taskPayload,
                    Thread.currentThread().isVirtual(),
                    Instant.now()
            );
        });
    }

    public CompletableFuture<String> executeProtectedAgentCall(
            String agentId,
            String taskPayload,
            Supplier<String> remoteCall
    ) {
        if (!bulkhead.tryAcquirePermission()) {
            return CompletableFuture.completedFuture(
                    fallbackExternalAgent(agentId, taskPayload, BulkheadFullException.createBulkheadFullException(bulkhead))
            );
        }

        AtomicBoolean bulkheadReleased = new AtomicBoolean(false);

        if (!circuitBreaker.tryAcquirePermission()) {
            releaseBulkheadOnce(bulkheadReleased);
            return CompletableFuture.completedFuture(
                    fallbackExternalAgent(agentId, taskPayload, CallNotPermittedException.createCallNotPermittedException(circuitBreaker))
            );
        }

        AtomicBoolean cbRecorded = new AtomicBoolean(false);
        long startNanos = circuitBreaker.getCurrentTimestamp();

        try {
            Supplier<CompletableFuture<String>> futureSupplier = () ->
                    CompletableFuture.supplyAsync(() -> {
                        try {
                            String result = remoteCall.get();
                            if (cbRecorded.compareAndSet(false, true)) {
                                long duration = circuitBreaker.getCurrentTimestamp() - startNanos;
                                circuitBreaker.onSuccess(duration, circuitBreaker.getTimestampUnit());
                            }
                            return result;
                        } catch (Throwable ex) {
                            if (cbRecorded.compareAndSet(false, true)) {
                                long duration = circuitBreaker.getCurrentTimestamp() - startNanos;
                                circuitBreaker.onError(duration, circuitBreaker.getTimestampUnit(), ex);
                            }
                            throw ex;
                        } finally {
                            releaseBulkheadOnce(bulkheadReleased);
                        }
                    }, Executors.newVirtualThreadPerTaskExecutor());

            return timeLimiter.executeCompletionStage(timeoutScheduler, futureSupplier)
                    .toCompletableFuture()
                    .exceptionally(throwable -> {
                        Throwable cause = unwrap(throwable);
                        if (cbRecorded.compareAndSet(false, true)) {
                            long duration = circuitBreaker.getCurrentTimestamp() - startNanos;
                            circuitBreaker.onError(duration, circuitBreaker.getTimestampUnit(), cause);
                        }
                        releaseBulkheadOnce(bulkheadReleased);
                        return fallbackExternalAgent(agentId, taskPayload, cause);
                    });
        } catch (Throwable unexpected) {
            if (cbRecorded.compareAndSet(false, true)) {
                long duration = circuitBreaker.getCurrentTimestamp() - startNanos;
                circuitBreaker.onError(duration, circuitBreaker.getTimestampUnit(), unexpected);
            }
            releaseBulkheadOnce(bulkheadReleased);
            return CompletableFuture.completedFuture(fallbackExternalAgent(agentId, taskPayload, unexpected));
        }
    }

    private void releaseBulkheadOnce(AtomicBoolean releasedFlag) {
        if (releasedFlag.compareAndSet(false, true)) {
            bulkhead.onComplete();
        }
    }

    private Throwable unwrap(Throwable throwable) {
        Throwable current = throwable;
        while ((current instanceof CompletionException || current instanceof ExecutionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    public String fallbackExternalAgent(String agentId, String taskPayload, Throwable throwable) {
        log.warn("Resilience4j fallback triggered for agent={} due to {}: {}",
                agentId, throwable.getClass().getSimpleName(), throwable.getMessage());

        return String.format(
                "FALLBACK | Agent=%s | CircuitState=%s | AvailableBulkheadPermits=%d | Reason=%s (%s)",
                agentId,
                circuitBreaker.getState(),
                bulkhead.getMetrics().getAvailableConcurrentCalls(),
                throwable.getClass().getSimpleName(),
                throwable.getMessage()
        );
    }

    @PreDestroy
    public void shutdown() {
        timeoutScheduler.shutdown();
        try {
            if (!timeoutScheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                timeoutScheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            timeoutScheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}