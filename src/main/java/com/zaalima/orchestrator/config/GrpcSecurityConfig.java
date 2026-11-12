package com.zaalima.orchestrator.config;

import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import net.devh.boot.grpc.server.interceptor.GrpcGlobalServerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class GrpcSecurityConfig {

    static final Metadata.Key<String> REGISTRATION_KEY =
            Metadata.Key.of("x-registration-key", Metadata.ASCII_STRING_MARSHALLER);

    @Bean
    @GrpcGlobalServerInterceptor
    public ServerInterceptor registrationKeyInterceptor(OrchestratorProperties props) {
        final byte[] expected = props.security().registrationKey().getBytes(StandardCharsets.UTF_8);
        return new ServerInterceptor() {
            @Override
            public <Q, S> ServerCall.Listener<Q> interceptCall(
                    ServerCall<Q, S> call, Metadata headers, ServerCallHandler<Q, S> next) {
                String provided = headers.get(REGISTRATION_KEY);
                boolean ok = provided != null && MessageDigest.isEqual(
                        provided.getBytes(StandardCharsets.UTF_8), expected);
                if (!ok) {
                    call.close(Status.UNAUTHENTICATED.withDescription("Missing or invalid x-registration-key"),
                            new Metadata());
                    return new ServerCall.Listener<>() {};
                }
                return next.startCall(call, headers);
            }
        };
    }
}
