package com.zaalima.orchestrator.grpc;

import com.google.protobuf.Timestamp;
import com.zaalima.orchestrator.model.Agent;
import com.zaalima.orchestrator.service.AgentRegistryService;
import com.zaalima.orchestrator.service.EndpointValidator;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.time.Instant;
import java.util.HashSet;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * gRPC front door of the orchestrator. It holds no business logic of its own:
 * it validates input, translates protobuf messages <-> Agent objects and delegates to
 * {@link AgentRegistryService}, the same registry the REST controller uses.
 */
@Component
public class AgentRegistryGrpcService extends AgentRegistryGrpc.AgentRegistryImplBase {

    static final int MAX_NAME_LENGTH = 100;
    static final int MAX_AGENT_ID_LENGTH = 128;

    private final AgentRegistryService registry;
    private final int heartbeatIntervalSeconds;

    public AgentRegistryGrpcService(
            AgentRegistryService registry,
            @Value("${orchestrator.heartbeat-interval-seconds:15}") int heartbeatIntervalSeconds) {
        if (heartbeatIntervalSeconds <= 0) {
            throw new IllegalArgumentException(
                    "orchestrator.heartbeat-interval-seconds must be greater than 0, but was " + heartbeatIntervalSeconds);
        }
        this.registry = registry;
        this.heartbeatIntervalSeconds = heartbeatIntervalSeconds;
    }

    @Override
    public void register(RegisterRequest req, StreamObserver<RegisterResponse> out) {
        String name = req.getName().trim();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            invalid(out, "name is required (1-" + MAX_NAME_LENGTH + " characters)");
            return;
        }
        if (!EndpointValidator.isValid(req.getEndpoint())) {
            invalid(out, "endpoint must be a URL such as http://host:7001 (http, https, grpc or grpcs)");
            return;
        }
        Agent a = registry.register(name, req.getEndpoint().trim(), new HashSet<>(req.getCapabilitiesList()));
        out.onNext(RegisterResponse.newBuilder()
                .setAgentId(a.getAgentId())
                .setHeartbeatIntervalSeconds(heartbeatIntervalSeconds)
                .build());
        out.onCompleted();
    }

    @Override
    public void heartbeat(HeartbeatRequest req, StreamObserver<HeartbeatResponse> out) {
        if (!validAgentId(req.getAgentId())) {
            invalid(out, "agent_id is required");
            return;
        }
        if (registry.heartbeat(req.getAgentId()).isEmpty()) {
            out.onError(Status.NOT_FOUND
                    .withDescription("unknown agent_id, please re-register").asRuntimeException());
            return;
        }
        out.onNext(HeartbeatResponse.newBuilder().setAcknowledged(true).build());
        out.onCompleted();
    }

    @Override
    public void deregister(DeregisterRequest req, StreamObserver<DeregisterResponse> out) {
        if (!validAgentId(req.getAgentId())) {
            invalid(out, "agent_id is required");
            return;
        }
        out.onNext(DeregisterResponse.newBuilder().setRemoved(registry.deregister(req.getAgentId())).build());
        out.onCompleted();
    }

    @Override
    public void listAgents(ListAgentsRequest req, StreamObserver<ListAgentsResponse> out) {
        ListAgentsResponse.Builder resp = ListAgentsResponse.newBuilder();
        registry.all().forEach(a -> resp.addAgents(toProto(a)));
        out.onNext(resp.build());
        out.onCompleted();
    }

    private static boolean validAgentId(String agentId) {
        return agentId != null && !agentId.isBlank() && agentId.length() <= MAX_AGENT_ID_LENGTH;
    }

    private static void invalid(StreamObserver<?> out, String message) {
        out.onError(Status.INVALID_ARGUMENT.withDescription(message).asRuntimeException());
    }

    private static AgentInfo toProto(Agent a) {
        return AgentInfo.newBuilder()
                .setAgentId(nullToEmpty(a.getAgentId()))
                .setName(nullToEmpty(a.getAgentName()))
                .setEndpoint(nullToEmpty(a.getEndpoint()))
                .addAllCapabilities(a.getCapabilities())
                .setRegisteredAt(ts(a.getRegisteredAt()))
                .setLastHeartbeat(ts(a.getLastHeartbeat()))
                .build();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    /** Never returns null: a missing time becomes the protobuf default (1970-01-01) instead of crashing. */
    private static Timestamp ts(Instant i) {
        if (i == null) {
            return Timestamp.getDefaultInstance();
        }
        return Timestamp.newBuilder().setSeconds(i.getEpochSecond()).setNanos(i.getNano()).build();
    }
}
