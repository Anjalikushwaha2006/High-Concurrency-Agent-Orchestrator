package com.zaalima.orchestrator.grpc.client;

import com.zaalima.orchestrator.grpc.*;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.Metadata;
import io.grpc.stub.MetadataUtils;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Small client library an agent (or a test) uses to talk to the orchestrator over gRPC.
 * Adds the registration key to every call and a deadline so calls can never hang forever.
 */
public class AgentRegistryClient implements AutoCloseable {

    private static final Metadata.Key<String> KEY =
            Metadata.Key.of("x-registration-key", Metadata.ASCII_STRING_MARSHALLER);
    private static final long DEADLINE_SECONDS = 5;

    private final ManagedChannel channel;
    private final AgentRegistryGrpc.AgentRegistryBlockingStub stub;

    /** Plaintext connection: fine for local dev. Use TLS (mTLS) in production. */
    public AgentRegistryClient(String host, int port, String registrationKey) {
        this(ManagedChannelBuilder.forAddress(host, port).usePlaintext().build(), registrationKey);
    }

    public AgentRegistryClient(ManagedChannel channel, String registrationKey) {
        this.channel = channel;
        Metadata headers = new Metadata();
        headers.put(KEY, registrationKey);
        this.stub = AgentRegistryGrpc.newBlockingStub(channel)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers));
    }

    public RegisterResponse register(String name, String endpoint, List<String> capabilities) {
        return call().register(RegisterRequest.newBuilder()
                .setName(name).setEndpoint(endpoint).addAllCapabilities(capabilities).build());
    }

    public boolean heartbeat(String agentId) {
        return call().heartbeat(HeartbeatRequest.newBuilder().setAgentId(agentId).build()).getAcknowledged();
    }

    public boolean deregister(String agentId) {
        return call().deregister(DeregisterRequest.newBuilder().setAgentId(agentId).build()).getRemoved();
    }

    public List<AgentInfo> listAgents() {
        return call().listAgents(ListAgentsRequest.getDefaultInstance()).getAgentsList();
    }

    private AgentRegistryGrpc.AgentRegistryBlockingStub call() {
        return stub.withDeadlineAfter(DEADLINE_SECONDS, TimeUnit.SECONDS);
    }

    @Override
    public void close() {
        channel.shutdown();
        try {
            if (!channel.awaitTermination(5, TimeUnit.SECONDS)) channel.shutdownNow();
        } catch (InterruptedException e) {
            channel.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
