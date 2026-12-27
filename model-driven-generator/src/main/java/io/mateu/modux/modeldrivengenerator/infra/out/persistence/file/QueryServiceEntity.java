package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

public record QueryServiceEntity(
        String id,
        String name,
        String boundedContextId,
        String description,
        List<QueryOperationEntity> operations,
        /** Exposed as a gRPC API — required when consumed from a boundedContext deployed in another service. */
        boolean exposedAsGrpc
,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId,
        /** With locally managed permissions, the one reading its rows asks for. */
        String permissionId
) implements Identifiable {

    /** Backward-compatible constructor (pre-permissionId callers). */
    public QueryServiceEntity(String id, String name, String boundedContextId, String description, List<QueryOperationEntity>
            operations, boolean exposedAsGrpc, String projectId) {
        this(id, name, boundedContextId, description, operations, exposedAsGrpc, projectId, null);
    }

    /** Backward-compatible constructor (pre-exposedAsGrpc callers and stores). */
    public QueryServiceEntity(String id, String name, String boundedContextId, String description,
                              List<QueryOperationEntity> operations) {
        this(id, name, boundedContextId, description, operations, false, null);
    }
}
