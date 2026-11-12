package com.zaalima.orchestrator.config;

import java.util.concurrent.Executors;
import net.devh.boot.grpc.server.serverfactory.GrpcServerConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring's Tomcat is switched to virtual threads by spring.threads.virtual.enabled=true.
 * gRPC has its own executor, so we point it at a virtual-thread-per-task executor too.
 */
@Configuration
public class VirtualThreadGrpcConfig {

    @Bean
    public GrpcServerConfigurer virtualThreadGrpcConfigurer() {
        return serverBuilder -> serverBuilder.executor(Executors.newVirtualThreadPerTaskExecutor());
    }
}
