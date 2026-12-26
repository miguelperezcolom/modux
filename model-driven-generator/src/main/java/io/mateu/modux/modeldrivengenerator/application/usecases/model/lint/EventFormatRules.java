package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.avro.AvroSchemas;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.integrationevent.vo.IntegrationEventSerializationFormat;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DeploymentEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.IntegrationEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkflowEntity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * How events travel: the format must be one modux generates, an event a workflow listens to must
 * be JSON (EventConductor reads JSON), and an AVRO event must stay compatible with its released
 * schema — {@code schemas/avro/<Event>.avsc} next to the model: the new schema must read what the
 * old one wrote (BACKWARD), or consumers break on data already in the topic.
 */
public final class EventFormatRules {

    private static final Set<String> FORMATS = Set.of(AvroSchemas.JSON, AvroSchemas.AVRO);

    private EventFormatRules() {
    }

    public static List<LintFinding> check(Collection<Object> elements, Path modelDir) {
        var findings = new ArrayList<LintFinding>();
        var project = elements.stream().filter(ProjectEntity.class::isInstance).map(ProjectEntity.class::cast).findFirst().orElse(null);
        Map<String, ModelEntity> models = elements.stream().filter(ModelEntity.class::isInstance).map(ModelEntity.class::cast)
                .collect(Collectors.toMap(ModelEntity::id, m -> m, (a, b) -> a));
        if (project != null && project.eventFormat() != null && !project.eventFormat().isBlank()
                && !FORMATS.contains(project.eventFormat().toUpperCase())) {
            findings.add(new LintFinding("event-format", LintSeverity.ERROR, "ProjectEntity", project.id(), project.name(),
                    "eventFormat '" + project.eventFormat() + "' is not one modux generates: JSON or AVRO."));
        }
        var listened = elements.stream().filter(WorkflowEntity.class::isInstance).map(WorkflowEntity.class::cast)
                .flatMap(w -> {
                    var names = new ArrayList<String>();
                    if (w.triggerEvent() != null) names.add(w.triggerEvent());
                    if (w.steps() != null) w.steps().forEach(st -> { if (st.completionEventName() != null) names.add(st.completionEventName()); });
                    return names.stream();
                }).collect(Collectors.toSet());
        for (var element : elements) {
            if (element instanceof IntegrationEventEntity declared && declared.serializationFormat() != null
                    && declared.serializationFormat() != IntegrationEventSerializationFormat.JSON) {
                findings.add(new LintFinding("event-format", LintSeverity.WARNING, "IntegrationEventEntity", declared.id(), declared.name(),
                        "serializationFormat '" + declared.serializationFormat() + "' has no effect: it travels as JSON. For AVRO,"
                                + " publish the domain event itself (integration: true)."));
            }
            if (element instanceof DeploymentEntity deployment && deployment.environments() != null) {
                deployment.environments().stream().filter(e -> e.schemaRegistryUrl() != null && e.schemaRegistryUrl().matches("[^/]*//[^/]*@.*"))
                        .forEach(e -> findings.add(new LintFinding("event-format", LintSeverity.ERROR, "DeploymentEntity", deployment.id(), e.environment(),
                                "schemaRegistryUrl carries a user or a password: they go in the Secret {project}-schema-registry, never in the model.")));
            }
            if (!(element instanceof DomainEventEntity event)) continue;
            var format = AvroSchemas.formatOf(event, project);
            if (!FORMATS.contains(format)) {
                findings.add(new LintFinding("event-format", LintSeverity.ERROR, "DomainEventEntity", event.id(), event.name(),
                        "serializationFormat '" + format + "' is not one modux generates: JSON or AVRO."));
                continue;
            }
            if (!AvroSchemas.AVRO.equals(format)) continue;
            if (listened.contains(event.name())) {
                findings.add(new LintFinding("event-format", LintSeverity.ERROR, "DomainEventEntity", event.id(), event.name(),
                        "A workflow listens to '" + event.name() + "', and EventConductor reads JSON: give it"
                                + " serializationFormat: JSON."));
            }
            var baseline = modelDir == null ? null : modelDir.resolve("schemas/avro/" + event.name() + ".avsc");
            var modelId = event.integrationModelId() != null && !event.integrationModelId().isBlank() ? event.integrationModelId() : event.modelId();
            if (baseline == null || !Files.exists(baseline) || modelId == null) continue;
            try {
                var released = new org.apache.avro.Schema.Parser().parse(Files.readString(baseline));
                var current = new org.apache.avro.Schema.Parser().parse(new com.fasterxml.jackson.databind.ObjectMapper()
                        .writeValueAsString(AvroSchemas.schemaOf(event.name(), released.getNamespace(), modelId, models::get)));
                var result = org.apache.avro.SchemaCompatibility.checkReaderWriterCompatibility(current, released);
                if (result.getType() != org.apache.avro.SchemaCompatibility.SchemaCompatibilityType.COMPATIBLE) {
                    findings.add(new LintFinding("avro-compatibility", LintSeverity.ERROR, "DomainEventEntity", event.id(), event.name(),
                            "The Avro schema of '" + event.name() + "' cannot read what its released schema (" + baseline.getFileName()
                                    + ") wrote: " + result.getResult().getIncompatibilities().stream()
                                    .map(i -> i.getType() + " at " + i.getLocation()).collect(Collectors.joining("; "))
                                    + ". Keep the change compatible (add optional fields, don't change types) or publish a new event."));
                }
            } catch (Exception e) {
                findings.add(new LintFinding("avro-compatibility", LintSeverity.WARNING, "DomainEventEntity", event.id(), event.name(),
                        "Could not compare with " + baseline + ": " + e.getMessage()));
            }
        }
        return findings;
    }
}
