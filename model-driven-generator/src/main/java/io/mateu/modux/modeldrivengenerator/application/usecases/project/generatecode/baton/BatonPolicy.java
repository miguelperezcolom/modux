package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.baton;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionPolicies;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.*;
import java.util.*;
import java.util.function.Function;

/** Conservative admission at generation time. Runtime authorization still belongs to the service. */
public final class BatonPolicy {
    private BatonPolicy() {}

    public enum Classification {
        NONE, PII, SENSITIVE, UNKNOWN;

        Classification combine(Classification other) {
            return compareTo(other) >= 0 ? this : other;
        }
    }

    public static Classification shape(String id, Function<String, ModelEntity> models) {
        return inspect(id, models, new HashSet<>());
    }

    private static Classification inspect(String id, Function<String, ModelEntity> models, Set<String> visiting) {
        if (id == null) return Classification.NONE;
        var model = models.apply(id);
        if (model == null || model.fields() == null || !visiting.add(id)) return Classification.UNKNOWN;
        var result = Classification.NONE;
        for (var field : model.fields()) {
            if (field.piiClassification() != null)
                result = result.combine(Classification.valueOf(field.piiClassification().name()));
            if (field.entityId() != null || field.valueObjectId() != null || field.contentTypeId() != null
                    || field.referenceAggregateId() != null
                    || (field.modelId() == null && field.type() == null && !field.isEnum()))
                return Classification.UNKNOWN;
            result = result.combine(inspect(field.modelId(), models, visiting));
        }
        visiting.remove(id);
        return result;
    }

    public static Classification rag(RagEntity rag, Function<String, ReadModelEntity> reads,
                                     Function<String, ModelEntity> models) {
        if (rag == null || empty(rag.sourceReadModelIds()) || !empty(rag.contentSources())
                || !empty(rag.sourceExternalTableIds()) || !empty(rag.sourceApiIds())
                || !empty(rag.sourceExternalSystemIds()) || !empty(rag.sourceBoundedContextIds()))
            return Classification.UNKNOWN;
        var result = Classification.NONE;
        for (var id : rag.sourceReadModelIds()) {
            var read = reads.apply(id);
            if (read == null || read.modelId() == null) return Classification.UNKNOWN;
            result = result.combine(shape(read.modelId(), models));
        }
        return result;
    }

    private static boolean empty(List<?> values) {
        return values == null || values.isEmpty();
    }

    public static String decision(UseCaseEntity useCase, List<String> roles, boolean exchange, boolean browserReview,
                                  Classification input, Classification output) {
        if (useCase.aiOperationType() == null) return "MISSING_INTENT";
        if (!useCase.exposedAsRest()) return "NO_REST_ENDPOINT";
        if (!exchange) return "NO_TOKEN_EXCHANGE";
        if (useCase.publicAccess() || empty(roles)
                || roles.stream().anyMatch(role -> role.isBlank() || role.equals(PermissionPolicies.NOBODY)))
            return "MISSING_ROLE_POLICY";
        // the generated services check roles, not scopes: offering it would promise a limit nobody applies
        if (!empty(useCase.allowedScopes())) return "SCOPES_NOT_ENFORCED";
        if (input != Classification.NONE || output != Classification.NONE) return "RESTRICTED_SCHEMA";
        if (useCase.aiOperationType() == UseCaseEntity.AiOperationType.QUERY && useCase.steps() != null) {
            for (var step : useCase.steps()) {
                if (step.type() == null) return "UNVERIFIED_QUERY";
                switch (step.type().phase()) {
                    case GATHER, TRANSFORM, GUARD -> {}
                    default -> { return "UNVERIFIED_QUERY"; }
                }
            }
        }
        // Baton turns every parameter of the document, headers included, into an argument the model fills in: an
        // agent may only propose, and somebody signed in at the service decides. No browser review, no offer.
        if (useCase.aiOperationType() == UseCaseEntity.AiOperationType.COMMAND && !browserReview) return "NO_TRUSTED_CONFIRMATION_CHANNEL";
        return "ALLOW";
    }
}
