package com.zaalima.orchestrator.grpc;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.ServerInterceptors;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Starts and stops the gRPC server together with the Spring application.
 * Plain grpc-java (no third-party Spring starter), so it works with any Spring Boot version.
 *
 * Configuration (see application.properties):
 *   grpc.server.port                       -1 = gRPC disabled, 0 = random free port, 1-65535 = that port (default 9090)
 *   orchestrator.security.registration-key the shared key; comes from the ORCHESTRATOR_REGISTRATION_KEY env var.
 *                                          It is REQUIRED whenever the server is enabled; startup fails without it.
 * Every call goes through {@link RegistrationKeyInterceptor} and runs on a virtual thread.
 */
@Component
public class GrpcServerLifecycle implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(GrpcServerLifecycle.class);

    private final AgentRegistryGrpcService service;
    private final int port;
    private final String registrationKey;

    private volatile Server server;
    private volatile ExecutorService executor;

    public GrpcServerLifecycle(
            AgentRegistryGrpcService service,
            @Value("${grpc.server.port:9090}") int port,
            @Value("${orchestrator.security.registration-key:}") String registrationKey) {
        if (port < -1 || port > 65535) {
            throw new IllegalArgumentException("grpc.server.port must be -1 (disabled), 0 (random) or 1-65535, but was " + port);
        }
        this.service = service;
        this.port = port;
        this.registrationKey = registrationKey;
    }

    @Override
    public void start() {
        if (port == -1) {
            log.info("gRPC server disabled (grpc.server.port=-1)");
            return;
        }
        if (registrationKey == null || registrationKey.isBlank()) {
            throw new IllegalStateException(
                    "gRPC registration key is not set. Set the ORCHESTRATOR_REGISTRATION_KEY environment variable "
                            + "(or set grpc.server.port=-1 to run without the gRPC server).");
        }
        try {
            executor = Executors.newVirtualThreadPerTaskExecutor();
            server = ServerBuilder.forPort(port)
                    .executor(executor)
                    .addService(ServerInterceptors.intercept(service, new RegistrationKeyInterceptor(registrationKey)))
                    .build()
                    .start();
            log.info("gRPC server started on port {}", server.getPort());
        } catch (IOException e) {
            throw new IllegalStateException("Could not start gRPC server on port " + port, e);
        }
    }

    @Override
    public void stop() {
        Server s = server;
        if (s == null) {
            return;
        }
        s.shutdown();
        try {
            if (!s.awaitTermination(5, TimeUnit.SECONDS)) {
                s.shutdownNow();
            }
        } catch (InterruptedException e) {
            s.shutdownNow();
            Thread.currentThread().interrupt();
        }
        if (executor != null) {
            executor.shutdown();
        }
        server = null;
        log.info("gRPC server stopped");
    }

    @Override
    public boolean isRunning() {
        Server s = server;
        return s != null && !s.isShutdown();
    }

    /** The port actually in use (useful when grpc.server.port=0). Only valid while running. */
    public int getPort() {
        Server s = server;
        if (s == null) {
            throw new IllegalStateException("gRPC server is not running");
        }
        return s.getPort();
    }
}
