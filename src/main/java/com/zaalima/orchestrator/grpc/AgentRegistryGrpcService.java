package com.zaalima.orchestrator.grpc;

import com.google.protobuf.Timestamp;
import com.zaalima.orchestrator.config.OrchestratorProperties;
import com.zaalima.orchestrator.domain.Agent;
import com.zaalima.orchestrator.service.AgentRegistryService;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import java.time.Instant;
import java.util.HashSet;
import net.devh.boot.grpc.server.service.GrpcService;

/**
 * gRPC front door of the orchestrator. It holds no business logic of its own:
 * it translates protobuf messages <-> domain objects and delegates to
 * {@link AgentRegistryService}, the same service the REST controller uses.
 */
@GrpcService
public class AgentRegistryGrpcService extends AgentRegistryGrpc.AgentRegistryImplBase {

    private final AgentRegistryService registry;
    private final OrchestratorProperties props;

    public AgentRegistryGrpcService(AgentRegistryService registry, OrchestratorProperties props) {
        this.registry = registry;
        this.props = props;
    }

    @Override
    public void register(RegisterRequest req, StreamObserver<RegisterResponse> out) {
        if (req.getName().isBlank() || req.getEndpoint().isBlank()) {
            out.onError(Status.INVALID_ARGUMENT
                    .withDescription("name and endpoint are required").asRuntimeException());
            return;
        }
        Agent a = registry.register(req.getName(), req.getEndpoint(), new HashSet<>(req.getCapabilitiesList()));
        out.onNext(RegisterResponse.newBuilder()
                .setAgentId(a.id())
                .setHeartbeatIntervalSeconds(props.heartbeatIntervalSeconds())
                .build());
        out.onCompleted();
    }

    @Override
    public void heartbeat(HeartbeatRequest req, StreamObserver<HeartbeatResponse> out) {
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

    private static AgentInfo toProto(Agent a) {
        return AgentInfo.newBuilder()
                .setAgentId(a.id())
                .setName(a.name())
                .setEndpoint(a.endpoint())
                .addAllCapabilities(a.capabilities())
                .setRegisteredAt(ts(a.registeredAt()))
                .setLastHeartbeat(ts(a.lastHeartbeat()))
                .build();
    }

    private static Timestamp ts(Instant i) {
        return Timestamp.newBuilder().setSeconds(i.getEpochSecond()).setNanos(i.getNano()).build();
    }
}
