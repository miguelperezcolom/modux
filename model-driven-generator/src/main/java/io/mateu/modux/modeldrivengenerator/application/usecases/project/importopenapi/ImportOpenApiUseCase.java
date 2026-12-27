package io.mateu.modux.modeldrivengenerator.application.usecases.project.importopenapi;

import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity;
import io.swagger.parser.OpenAPIParser;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ImportOpenApiUseCase {

    final ModelStore repository;

    @SneakyThrows
    public void handle(ImportOpenApiCommand command) {
        var openApi = new OpenAPIParser()
                .readLocation(command.filePath(), null, null)
                .getOpenAPI();

        // a valid identifier for the gateway name (real OpenAPI titles often contain spaces)
        String name = OpenApiGatewayMapper.pascalCase(openApi.getInfo().getTitle());

        var result = OpenApiGatewayMapper.map(openApi, command.operations());

        // upsert the typed models derived from the OpenAPI schemas (deterministic ids → re-import updates)
        // A model already there keeps the fields the import does not bring: two specs of one vendor
        // share schema names (a PMS's companyType in its reservation and profile specs differ), and a mapping that writes
        // a field only one of them has must not break when the other is imported.
        result.models().forEach(model -> repository.save(mergeModel(
                repository.findById(model.id(), io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity.class)
                        .orElse(null), model)));

        String baseUrl = "";
        if (openApi.getServers() != null && !openApi.getServers().isEmpty()) {
            baseUrl = openApi.getServers().get(0).getUrl();
        }

        var existing = repository.findAllOfType(GatewayEntity.class).stream()
                .filter(g -> name.equals(g.name()))
                .findFirst();

        GatewayEntity gatewayEntity;
        if (existing.isPresent()) {
            GatewayEntity g = existing.get();
            // preserve any auth/credentials and the base URL the user configured; merge the operations
            gatewayEntity = new GatewayEntity(
                    g.id(), g.name(), g.serviceId(),
                    g.baseUrl() != null && !g.baseUrl().isBlank() ? g.baseUrl() : baseUrl,
                    g.authType(), g.authUsername(), g.authPassword(), g.authApiKeyHeaderName(),
                    g.authBearerToken(), g.authOAuth2ClientId(), g.authOAuth2ClientSecret(),
                    g.authOAuth2TokenUrl(), g.authOAuth2Scopes(),
                    mergeOperations(g.operations(), result.operations(), command.operations() != null),
                    g.rateLimitEnabled(), g.rateLimitRequestsPerSecond(), g.rateLimitBurstSize(),
                    g.corsEnabled(), g.corsAllowedOrigins(), g.globalTimeoutMs(), g.projectId(), g.testDouble(),
                    g.integrationPolicy());
        } else {
            String serviceId = command.serviceId() != null && !command.serviceId().isBlank()
                    ? command.serviceId() : null;
            var auth = result.auth();
            gatewayEntity = new GatewayEntity(
                    UUID.randomUUID().toString(), name, serviceId, baseUrl,
                    auth.type(), null, null, auth.apiKeyHeaderName(),
                    null, null, null, auth.oauthTokenUrl(), auth.oauthScopes(), result.operations(),
                    false, null, null, false, null, null, null);
        }

        repository.save(gatewayEntity);
        log.info("Saved gateway '{}' with {} operations and {} models (auth: {})",
                name, result.operations().size(), result.models().size(), result.auth().type());

        if (command.serviceId() != null && !command.serviceId().isBlank()) {
            repository.findById(command.serviceId(), ServiceEntity.class).ifPresent(service -> {
                if (!service.gatewayIds().contains(gatewayEntity.id())) {
                    var updatedIds = new ArrayList<>(service.gatewayIds());
                    updatedIds.add(gatewayEntity.id());
                    ServiceEntity updated = service.toBuilder().gatewayIds(updatedIds).build();
                    repository.save(updated);
                }
            });
        }
    }

    /** The imported model, plus the fields of the one already there that it does not have (by name). */
    static io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity mergeModel(
            io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity existing,
            io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity imported) {
        if (existing == null || existing.fields() == null || existing.fields().isEmpty()) return imported;
        var fields = new java.util.ArrayList<>(imported.fields() == null ? java.util.List.of() : imported.fields());
        var names = fields.stream().map(f -> f.name()).collect(java.util.stream.Collectors.toSet());
        existing.fields().stream().filter(f -> !names.contains(f.name())).forEach(fields::add);
        return new io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity(imported.id(), imported.name(),
                fields, imported.validations(), existing.projectId() != null ? existing.projectId() : imported.projectId());
    }

    /**
     * A re-import of a spec into a gateway that exists. An operation already there (by name) keeps
     * its id — use-case steps point at it — and its resilience settings; what the spec says about it
     * (method, path, models, parameters) is refreshed. New operations are added. One the import did
     * not bring stays when the import was narrowed to some operations ({@code -Dmodux.operations});
     * a whole-spec import drops the ones the spec no longer has.
     */
    static java.util.List<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayOperationEntity> mergeOperations(
            java.util.List<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayOperationEntity> existing,
            java.util.List<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayOperationEntity> imported,
            boolean narrowed) {
        var before = existing == null ? java.util.List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayOperationEntity>of() : existing;
        var merged = new java.util.ArrayList<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayOperationEntity>();
        var importedNames = imported.stream().map(o -> o.name()).collect(java.util.stream.Collectors.toSet());
        for (var old : before) {
            var fresh = imported.stream().filter(o -> o.name().equals(old.name())).findFirst();
            if (fresh.isPresent()) merged.add(refreshed(old, fresh.get()));
            else if (narrowed) merged.add(old);
        }
        var known = before.stream().map(o -> o.name()).collect(java.util.stream.Collectors.toSet());
        imported.stream().filter(o -> !known.contains(o.name())).forEach(merged::add);
        return merged;
    }

    private static io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayOperationEntity refreshed(
            io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayOperationEntity old,
            io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayOperationEntity fresh) {
        return new io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayOperationEntity(
                old.id(), fresh.name(), fresh.httpMethod(), fresh.path(), fresh.inputModelId(), fresh.outputModelId(),
                old.timeoutMs(), old.retryMaxAttempts(), old.retryWaitDurationMs(), old.circuitBreakerEnabled(),
                old.circuitBreakerFailureRateThreshold(), old.circuitBreakerSlidingWindowSize(), fresh.parameters());
    }
}
