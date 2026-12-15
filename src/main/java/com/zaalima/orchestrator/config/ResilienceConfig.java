package com.zaalima.orchestrator.config;

import com.zaalima.orchestrator.service.ExternalAgentGatewayService;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.micrometer.tagged.TaggedBulkheadMetrics;
import io.github.resilience4j.micrometer.tagged.TaggedCircuitBreakerMetrics;
import io.github.resilience4j.micrometer.tagged.TaggedTimeLimiterMetrics;
import io.github.resilience4j.timelimiter.TimeLimiterConfig;
import io.github.resilience4j.timelimiter.TimeLimiterRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration
public class ResilienceConfig {

    @Bean
    public CircuitBreakerRegistry circuitBreakerRegistry(
            @Value("${resilience4j.circuitbreaker.instances.externalAgentApi.slidingWindowSize:6}") int slidingWindowSize,
            @Value("${resilience4j.circuitbreaker.instances.externalAgentApi.minimumNumberOfCalls:4}") int minimumNumberOfCalls,
            @Value("${resilience4j.circuitbreaker.instances.externalAgentApi.failureRateThreshold:50}") float failureRateThreshold,
            @Value("${resilience4j.circuitbreaker.instances.externalAgentApi.waitDurationInOpenState:5s}") Duration waitDurationInOpenState,
            @Value("${resilience4j.circuitbreaker.instances.externalAgentApi.permittedNumberOfCallsInHalfOpenState:2}") int permittedHalfOpenCalls,
            @Value("${resilience4j.circuitbreaker.instances.externalAgentApi.automaticTransitionFromOpenToHalfOpenEnabled:true}") boolean autoTransition,
            ObjectProvider<MeterRegistry> meterRegistryProvider
    ) {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(slidingWindowSize)
                .minimumNumberOfCalls(minimumNumberOfCalls)
                .failureRateThreshold(failureRateThreshold)
                .waitDurationInOpenState(waitDurationInOpenState)
                .permittedNumberOfCallsInHalfOpenState(permittedHalfOpenCalls)
                .automaticTransitionFromOpenToHalfOpenEnabled(autoTransition)
                .build();

        CircuitBreakerRegistry registry = CircuitBreakerRegistry.of(config);
        registry.circuitBreaker(ExternalAgentGatewayService.INSTANCE_NAME, config);
        meterRegistryProvider.ifAvailable(mr -> TaggedCircuitBreakerMetrics.ofCircuitBreakerRegistry(registry).bindTo(mr));
        return registry;
    }

    @Bean
    public BulkheadRegistry bulkheadRegistry(
            @Value("${resilience4j.bulkhead.instances.externalAgentApi.maxConcurrentCalls:5}") int maxConcurrentCalls,
            @Value("${resilience4j.bulkhead.instances.externalAgentApi.maxWaitDuration:100ms}") Duration maxWaitDuration,
            ObjectProvider<MeterRegistry> meterRegistryProvider
    ) {
        BulkheadConfig config = BulkheadConfig.custom()
                .maxConcurrentCalls(maxConcurrentCalls)
                .maxWaitDuration(maxWaitDuration)
                .build();

        BulkheadRegistry registry = BulkheadRegistry.of(config);
        registry.bulkhead(ExternalAgentGatewayService.INSTANCE_NAME, config);
        meterRegistryProvider.ifAvailable(mr -> TaggedBulkheadMetrics.ofBulkheadRegistry(registry).bindTo(mr));
        return registry;
    }

    @Bean
    public TimeLimiterRegistry timeLimiterRegistry(
            @Value("${resilience4j.timelimiter.instances.externalAgentApi.timeoutDuration:2s}") Duration timeoutDuration,
            @Value("${resilience4j.timelimiter.instances.externalAgentApi.cancelRunningFuture:true}") boolean cancelRunningFuture,
            ObjectProvider<MeterRegistry> meterRegistryProvider
    ) {
        TimeLimiterConfig config = TimeLimiterConfig.custom()
                .timeoutDuration(timeoutDuration)
                .cancelRunningFuture(cancelRunningFuture)
                .build();

        TimeLimiterRegistry registry = TimeLimiterRegistry.of(config);
        registry.timeLimiter(ExternalAgentGatewayService.INSTANCE_NAME, config);
        meterRegistryProvider.ifAvailable(mr -> TaggedTimeLimiterMetrics.ofTimeLimiterRegistry(registry).bindTo(mr));
        return registry;
    }
}