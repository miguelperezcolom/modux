package io.mateu.modux.modeldrivengenerator.application.usecases.project.importarchimate;

import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.importarchimate.ArchimateReader.AmElement;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.boundedcontext.vo.SubdomainType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ArchimateElementEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ArchimateRelationEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.RequirementEntity;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Bootstraps the catalog from an ArchiMate model a team already has:
 * <ul>
 *   <li>an <b>ApplicationComponent</b> becomes a bounded context — or an external system when it is
 *       marked as one (property {@code modux} = {@code external});</li>
 *   <li>an <b>ApplicationEvent</b> a component triggers, flows to or realizes becomes a domain event
 *       of that context;</li>
 *   <li>a <b>Requirement</b> becomes a requirement;</li>
 *   <li>everything else (actors, nodes, data objects, motivation…) is kept as an ArchiMate element,
 *       drawn and related but generating no code; every relationship becomes an ArchiMate relation.</li>
 * </ul>
 * Ids are derived from the ArchiMate ids, so re-importing an evolved model updates in place, and
 * what was modelled in modux since (aggregates, use cases…) is kept.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ImportArchimateUseCase {

    private static final Set<String> OWNING_RELATIONS = Set.of("Triggering", "Flow", "Realization", "Assignment", "Composition");

    final ModelStore repository;

    public record Result(int boundedContexts, int externalSystems, int domainEvents, int elements, int relations) {}

    @SneakyThrows
    public Result handle(ImportArchimateCommand command) {
        var model = ArchimateReader.read(new File(command.filePath()));
        var projectId = repository.findAllOfType(ProjectEntity.class).stream().findFirst().map(ProjectEntity::id).orElse(null);
        var byAmId = new HashMap<String, AmElement>();
        model.elements().forEach(e -> byAmId.put(e.id(), e));
        var idMap = new HashMap<String, String>();
        int contexts = 0, externals = 0, events = 0, others = 0;

        // components first: events find their owner among them
        for (var e : model.elements()) {
            if (!"ApplicationComponent".equals(e.concept())) continue;
            if (isExternal(e)) {
                var id = "ext-am-" + slug(e.id());
                var existing = repository.findById(id, ExternalSystemEntity.class).orElse(null);
                repository.save(existing != null
                        ? existing.toBuilder().name(e.name()).description(or(e.documentation(), existing.description())).build()
                        : ExternalSystemEntity.builder().id(id).name(e.name()).description(e.documentation()).build());
                idMap.put(e.id(), id);
                externals++;
            } else {
                var id = "bc-am-" + slug(e.id());
                var existing = repository.findById(id, BoundedContextEntity.class).orElse(null);
                var subdomain = subdomain(e.properties());
                repository.save(existing != null
                        ? existing.toBuilder().name(e.name()).description(or(e.documentation(), existing.description()))
                                .subdomainType(subdomain != null ? subdomain : existing.subdomainType()).build()
                        : BoundedContextEntity.builder().id(id).name(e.name()).description(e.documentation())
                                .subdomainType(subdomain).aggregateIds(new ArrayList<>()).useCaseIds(new ArrayList<>())
                                .domainEventIds(new ArrayList<>()).projectId(projectId).build());
                idMap.put(e.id(), id);
                contexts++;
            }
        }

        var eventsByContext = new HashMap<String, Set<String>>();
        for (var e : model.elements()) {
            if ("ApplicationComponent".equals(e.concept())) continue;
            var owner = "ApplicationEvent".equals(e.concept()) ? ownerContext(e, model.relations(), idMap) : null;
            if (owner != null) {
                var id = "ev-am-" + slug(e.id());
                var existing = repository.findById(id, DomainEventEntity.class).orElse(null);
                repository.save(existing != null
                        ? new DomainEventEntity(id, javaName(e.name()), existing.modelId(), existing.publishAsIntegrationEvent(),
                                existing.integrationModelId(), existing.topicName(), existing.partitions(), existing.retentionMs(),
                                existing.serializationFormat(), existing.compressionType(), existing.deadLetterQueueEnabled(),
                                existing.deadLetterQueueName(), existing.maxDeliveryAttempts(), existing.schemaVersion(),
                                existing.routingKeyField(), existing.replayable(), existing.projectId(),
                                or(e.documentation(), existing.description()))
                        : new DomainEventEntity(id, javaName(e.name()), null, false, null, null, null, null, null, null,
                                false, null, null, null, null, false, projectId, e.documentation()));
                eventsByContext.computeIfAbsent(owner, k -> new LinkedHashSet<>()).add(id);
                idMap.put(e.id(), id);
                events++;
            } else {
                var id = "am-" + slug(e.id());
                var requirement = repository.findById(id, RequirementEntity.class);
                if (requirement.isPresent() || "Requirement".equals(e.concept()) && repository.findById(id, ArchimateElementEntity.class).isEmpty()) {
                    // what was said of it in modux since is kept; one imported when it was only a drawing stays one
                    repository.save(requirement.map(RequirementEntity::toBuilder).orElseGet(() -> RequirementEntity.builder().id(id).projectId(projectId))
                            .name(e.name()).description(or(e.documentation(), requirement.map(RequirementEntity::description).orElse(null))).build());
                } else {
                    repository.save(new ArchimateElementEntity(id, e.name(), e.concept(), e.documentation(), projectId));
                }
                idMap.put(e.id(), id);
                others++;
            }
        }
        eventsByContext.forEach((contextId, eventIds) -> repository.findById(contextId, BoundedContextEntity.class).ifPresent(ctx -> {
            var ids = new LinkedHashSet<>(ctx.domainEventIds() == null ? List.<String>of() : ctx.domainEventIds());
            ids.addAll(eventIds);
            repository.save(ctx.toBuilder().domainEventIds(new ArrayList<>(ids)).build());
        }));

        int relations = 0;
        for (var r : model.relations()) {
            var source = idMap.get(r.sourceId());
            var target = idMap.get(r.targetId());
            if (source == null || target == null) continue; // a relation on a relation, or on a diagram-only object
            // the event's ownership is now structural: no need to draw it twice
            if (source.startsWith("bc-am-") && target.startsWith("ev-am-") && OWNING_RELATIONS.contains(r.type())
                    && eventsByContext.getOrDefault(source, Set.of()).contains(target)) continue;
            repository.save(new ArchimateRelationEntity("amr-" + slug(r.id()), source, target,
                    r.type().toLowerCase(Locale.ROOT), r.name(), projectId));
            relations++;
        }
        var result = new Result(contexts, externals, events, others, relations);
        log.info("Imported ArchiMate model '{}': {}", model.name(), result);
        return result;
    }

    /** The bounded context that triggers, flows to, realizes… the event (the first one, in model order). */
    private static String ownerContext(AmElement event, List<ArchimateReader.AmRelation> relations, Map<String, String> idMap) {
        return relations.stream()
                .filter(r -> OWNING_RELATIONS.contains(r.type()) && event.id().equals(r.targetId()))
                .map(r -> idMap.get(r.sourceId()))
                .filter(id -> id != null && id.startsWith("bc-am-"))
                .findFirst().orElse(null);
    }

    private static boolean isExternal(AmElement e) {
        return e.properties().entrySet().stream().anyMatch(p ->
                "modux".equalsIgnoreCase(p.getKey()) && "external".equalsIgnoreCase(p.getValue()));
    }

    private static SubdomainType subdomain(Map<String, String> properties) {
        return properties.entrySet().stream()
                .filter(p -> "subdomain".equalsIgnoreCase(p.getKey()) && p.getValue() != null)
                .map(p -> p.getValue().trim().toUpperCase(Locale.ROOT))
                .filter(v -> v.equals("CORE") || v.equals("SUPPORTING") || v.equals("GENERIC"))
                .map(SubdomainType::valueOf).findFirst().orElse(null);
    }

    /** "Reserva confirmada" → ReservaConfirmada: an event becomes a class. */
    static String javaName(String name) {
        if (name == null || name.isBlank()) return "Evento";
        var sb = new StringBuilder();
        for (var part : name.trim().split("[^\\p{L}\\p{N}]+")) {
            if (part.isEmpty()) continue;
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.length() == 0 ? "Evento" : sb.toString();
    }

    static String slug(String id) {
        return id.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }

    private static String or(String a, String b) {
        return a != null && !a.isBlank() ? a : b;
    }
}
