package io.mateu.modux.modeldrivengenerator.application.usecases.model.topology;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity;

import java.util.List;

/**
 * Resolve the technology once per deployable service. Module identifiers remain logical identities,
 * independent of the runtime. Only an absent profile takes the legacy default.
 */
public record ServiceTarget(String serviceId, List<String> moduleIds, String profile, boolean defaulted, Status status) {
    public enum Status { SUPPORTED, UNAVAILABLE, UNKNOWN }

    public static final String DEFAULT = "java-spring-boot";

    public static ServiceTarget of(ServiceEntity service) {
        var defaulted = service.targetProfile() == null;
        var profile = defaulted ? DEFAULT : service.targetProfile();
        var status = switch (profile) {
            case DEFAULT -> Status.SUPPORTED;
            case "java-quarkus", "java-micronaut", "csharp-aspnetcore", "rust-axum" -> Status.UNAVAILABLE;
            default -> Status.UNKNOWN;
        };
        return new ServiceTarget(service.id(), service.moduleIds(), profile, defaulted, status);
    }

    /** The same diagnostic for model validation and direct generation. */
    public String problem() {
        return switch (status) {
            case SUPPORTED -> "";
            case UNAVAILABLE -> "No generator is installed for targetProfile '" + profile + "'. This build supports " + DEFAULT + ".";
            case UNKNOWN -> "Unknown targetProfile '" + profile + "'. This build supports " + DEFAULT + ".";
        };
    }

    public static void requireSupported(List<ServiceEntity> services) {
        var problems = services.stream().map(ServiceTarget::of).filter(t -> t.status != Status.SUPPORTED)
                .map(t -> t.serviceId + ": " + t.problem()).toList();
        if (!problems.isEmpty()) throw new IllegalArgumentException(String.join("\n", problems));
    }
}
