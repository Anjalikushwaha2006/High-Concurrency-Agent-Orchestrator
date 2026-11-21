package com.zaalima.orchestrator.grpc;

import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Runs before any gRPC method. Rejects the call with UNAUTHENTICATED unless the metadata
 * header "x-registration-key" is present AND matches the configured key.
 * The comparison takes the same time whatever the input, so the key cannot be guessed by timing.
 * The key itself comes from the ORCHESTRATOR_REGISTRATION_KEY environment variable (never from source code).
 */
public class RegistrationKeyInterceptor implements ServerInterceptor {

    static final Metadata.Key<String> REGISTRATION_KEY =
            Metadata.Key.of("x-registration-key", Metadata.ASCII_STRING_MARSHALLER);

    private final byte[] expected;

    public RegistrationKeyInterceptor(String registrationKey) {
        if (registrationKey == null || registrationKey.isBlank()) {
            throw new IllegalArgumentException("A registration key is required (set ORCHESTRATOR_REGISTRATION_KEY)");
        }
        this.expected = registrationKey.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public <Q, S> ServerCall.Listener<Q> interceptCall(
            ServerCall<Q, S> call, Metadata headers, ServerCallHandler<Q, S> next) {
        String provided = headers.get(REGISTRATION_KEY);
        boolean ok = provided != null
                && MessageDigest.isEqual(provided.getBytes(StandardCharsets.UTF_8), expected);
        if (!ok) {
            call.close(Status.UNAUTHENTICATED.withDescription("Missing or invalid x-registration-key"),
                    new Metadata());
            return new ServerCall.Listener<>() { };
        }
        return next.startCall(call, headers);
    }
}
