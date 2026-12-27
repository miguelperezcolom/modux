package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.ContentSupport;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ContentStoreBindingEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ContentStoreEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ContentStoreMode;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ContentTypeEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DeploymentEntity;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.FileStorageProvider;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;

import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/**
 * Contents (files, images, videos): what the model says about them and the generator would ignore,
 * could not generate, or would generate more open than it looks. That the ids exist is
 * {@code referential-integrity}'s job.
 */
public final class ContentRules {

    private ContentRules() {
    }

    public static List<LintFinding> check(Collection<?> elements) {
        var findings = new ArrayList<LintFinding>();
        var types = all(elements, ContentTypeEntity.class);
        var held = new HashSet<String>();

        for (var model : all(elements, ModelEntity.class)) {
            for (var field : fields(model)) {
                if (field.contentTypeId() == null || field.contentTypeId().isBlank()) continue;
                held.add(field.contentTypeId());
                if (!field.holdsContent()) {
                    findings.add(new LintFinding("content-field-type", LintSeverity.ERROR, "Model", model.id(), model.name(),
                            "Field '" + field.name() + "' has a content type but is not of type file: it would hold no content."));
                }
            }
        }
        for (var aggregate : all(elements, AggregateEntity.class)) {
            if (!ContentSupport.isEventSourced(aggregate)) continue;
            all(elements, ModelEntity.class).stream().filter(m -> m.id().equals(aggregate.modelId()))
                    .flatMap(m -> fields(m).stream()).filter(ModelFieldEntity::holdsContent)
                    .forEach(f -> findings.add(new LintFinding("content-event-sourced", LintSeverity.ERROR, "Aggregate",
                            aggregate.id(), aggregate.name(), "Field '" + f.name()
                            + "' holds a content, and an event-sourced aggregate has no row for it to belong to.")));
        }

        for (var type : types) {
            var sharing = type.sharing();
            if (sharing == null) continue;
            if (!validDuration(sharing.maxDuration())) {
                findings.add(new LintFinding("content-sharing-duration", LintSeverity.ERROR, "ContentType", type.id(), type.name(),
                        "Sharing's maxDuration '" + sharing.maxDuration() + "' is not a positive ISO-8601 duration (P7D, PT1H)."));
            }
            if (sharing.maxUses() != null && sharing.maxUses() < 1) {
                findings.add(new LintFinding("content-sharing-uses", LintSeverity.ERROR, "ContentType", type.id(), type.name(),
                        "Sharing's maxUses must be 1 or more."));
            }
            if (sharing.maxDuration() == null && sharing.maxUses() == null) {
                findings.add(new LintFinding("content-sharing-unlimited", LintSeverity.WARNING, "ContentType", type.id(), type.name(),
                        "Its links may never expire nor run out: whoever gets one keeps access until it is revoked."
                                + " Set sharing.maxDuration or sharing.maxUses."));
            }
            if (sharing.roleIds().isEmpty()) {
                findings.add(new LintFinding("content-sharing-anybody", LintSeverity.WARNING, "ContentType", type.id(), type.name(),
                        "Whoever sees it can share it with anybody. Set sharing.roleIds to say who may."));
            }
        }

        // two names that end up as one configuration would be one store, silently
        var bySlug = new HashMap<String, ContentStoreEntity>();
        for (var store : all(elements, ContentStoreEntity.class)) {
            var other = bySlug.putIfAbsent(ContentSupport.slugOf(store.name() != null ? store.name() : store.id()), store);
            if (other != null) {
                findings.add(new LintFinding("content-store-name", LintSeverity.ERROR, "ContentStore", store.id(), store.name(),
                        "Its name and '" + other.name() + "' become the same configuration: they would be one store."));
            }
        }

        var used = new HashSet<String>();
        types.stream().filter(t -> held.contains(t.id()))
                .forEach(t -> used.add(Objects.requireNonNullElse(t.contentStoreId(), "")));
        for (var deployment : all(elements, DeploymentEntity.class)) {
            for (var env : deployment.environments() == null ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEnvironmentConfigEntity>of() : deployment.environments()) {
                var bindings = env.contentStores() == null ? List.<ContentStoreBindingEntity>of() : env.contentStores();
                var provided = new HashSet<String>();
                for (var binding : bindings) {
                    if (binding.provider() != null && binding.provider() != FileStorageProvider.S3) {
                        findings.add(new LintFinding("content-store-provider", LintSeverity.ERROR, "Deployment", deployment.id(),
                                deployment.id(), env.environment() + ": provider " + binding.provider()
                                + " is not supported for contents. S3 covers every S3-compatible provider."));
                    }
                    if (binding.mode() != ContentStoreMode.DEPLOYED) provided.add(Objects.requireNonNullElse(binding.contentStoreId(), ""));
                }
                if (ContentSupport.isProduction(env.environment()) && !provided.containsAll(used)
                        && (env.backup() == null || !env.backup().usable())) {
                    findings.add(new LintFinding("content-store-production", LintSeverity.WARNING, "Deployment", deployment.id(),
                            deployment.id(), env.environment() + " keeps contents in a store installed with the system: one copy,"
                            + " no backup. Say in the environment's backup where its copies go, or bind a provider's store in contentStores."));
                }
            }
        }
        return findings;
    }

    private static List<ModelFieldEntity> fields(ModelEntity model) {
        return model.fields() == null ? List.of() : model.fields();
    }

    private static <T> List<T> all(Collection<?> elements, Class<T> type) {
        return elements.stream().filter(type::isInstance).map(type::cast).toList();
    }

    private static boolean validDuration(String text) {
        if (text == null) return true;
        try {
            var duration = Duration.parse(text);
            return !duration.isZero() && !duration.isNegative();
        } catch (DateTimeParseException notTimeBased) {
            return false;
        }
    }
}
