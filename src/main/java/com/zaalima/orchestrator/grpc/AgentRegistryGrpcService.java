package com.zaalima.orchestrator.grpc;

import com.google.protobuf.Timestamp;
import com.zaalima.orchestrator.model.Agent;
import com.zaalima.orchestrator.service.AgentRegistryService;
import com.zaalima.orchestrator.service.DuplicateAgentException;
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
        final Agent a;
        try {
            // Validation (name, endpoint) lives in AgentRegistryService, so REST and gRPC follow the same rules.
            a = registry.register(req.getName(), req.getEndpoint(), new HashSet<>(req.getCapabilitiesList()));
        } catch (IllegalArgumentException e) {
            invalid(out, e.getMessage());
            return;
        } catch (DuplicateAgentException e) {
            out.onError(Status.ALREADY_EXISTS.withDescription(e.getMessage()).asRuntimeException());
            return;
        }
        out.onNext(RegisterResponse.newBuilder()
                .setAgentId(a.getAgentId())
                .setHeartbeatIntervalSeconds(heartbeatIntervalSeconds)
                .build());
        out.onCompleted();
    }

    @Override
    public void heartbeat(HeartbeatRequest req, StreamObserver<HeartbeatResponse> out) {
        if (!validAgentId(req.getAgentId())) {
            invalid(out, "agent_id is required (1-" + AgentRegistryService.MAX_AGENT_ID_LENGTH + " characters)");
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
            invalid(out, "agent_id is required (1-" + AgentRegistryService.MAX_AGENT_ID_LENGTH + " characters)");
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
        return AgentRegistryService.isValidAgentId(agentId);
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
