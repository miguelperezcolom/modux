package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.CatalogReflection;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ApplicationEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.EntityEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.GatewayEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModuleEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProcessEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.QueryServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ReadModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SagaEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ScheduledTriggerEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SubscriptionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseStepEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ValueObjectEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Rules over the whole catalog — every element of every type — for what the generator assumes and
 * nothing checked before (see {@code docs/ontology/README.md}, axioms AX-101, AX-105, AX-106/122 and
 * AX-214). They need element types the {@link ModelSnapshot} does not carry (value objects,
 * triggers, gateways…), so they take the raw element list, like the {@code duplicate-id} check.
 *
 * <ul>
 *   <li>{@code typed-reference}: the referential check only asks that an id exist <em>somewhere</em>;
 *       an id of the wrong type passes it and then aborts generation (or silently drops the
 *       element). This asks that it be an id of the type the field names.</li>
 *   <li>{@code context-membership}: an element is generated only if exactly one bounded context
 *       lists it; unlisted it vanishes, listed twice it is generated twice.</li>
 *   <li>{@code java-type-name}: names that become Java type names must be Java identifiers.</li>
 *   <li>{@code legacy-orchestration}: sagas and processes are expressed as workflows now.</li>
 *   <li>{@code mapping-transform}: a mapping transformation of the closed catalog that cannot
 *       generate (no pattern, a template naming a field the source lacks…).</li>
 *   <li>{@code mapping-embedded-code}: Java written into a mapping — the model should hold
 *       definitions; a transformation of the catalog says the same without code.</li>
 * </ul>
 */
public final class CatalogRules {

    private CatalogRules() {}

    public static List<LintFinding> check(java.util.Collection<?> elements) {
        var findings = new ArrayList<LintFinding>();
        findings.addAll(typedReferences(elements));
        findings.addAll(contextMembership(elements));
        findings.addAll(javaTypeNames(elements));
        findings.addAll(unsafeNames(elements));
        findings.addAll(legacyOrchestration(elements));
        findings.addAll(mappingTransforms(elements));
        return findings;
    }

    // --- typed-reference ---------------------------------------------------------------------

    /** A reference field of some element type and the element type its ids must name. */
    record TypedField(Class<?> owner, String field, Class<?> target, LintSeverity severity) {}

    /**
     * ERROR where generation resolves the id with {@code orElseThrow} (a wrong type aborts it),
     * WARNING where it looks the id up leniently (a wrong type silently drops what it points at).
     */
    static final List<TypedField> TYPED_FIELDS = List.of(
            new TypedField(BoundedContextEntity.class, "aggregateIds", AggregateEntity.class, LintSeverity.ERROR),
            new TypedField(BoundedContextEntity.class, "entityIds", EntityEntity.class, LintSeverity.ERROR),
            new TypedField(BoundedContextEntity.class, "valueObjectIds", ValueObjectEntity.class, LintSeverity.ERROR),
            new TypedField(BoundedContextEntity.class, "useCaseIds", UseCaseEntity.class, LintSeverity.ERROR),
            new TypedField(BoundedContextEntity.class, "domainEventIds", DomainEventEntity.class, LintSeverity.ERROR),
            new TypedField(BoundedContextEntity.class, "subscriptionIds", SubscriptionEntity.class, LintSeverity.ERROR),
            new TypedField(BoundedContextEntity.class, "sagaIds", SagaEntity.class, LintSeverity.ERROR),
            new TypedField(BoundedContextEntity.class, "projectionIds", ProjectionEntity.class, LintSeverity.ERROR),
            new TypedField(BoundedContextEntity.class, "scheduledTriggerIds", ScheduledTriggerEntity.class, LintSeverity.ERROR),
            new TypedField(BoundedContextEntity.class, "domainServiceIds", DomainServiceEntity.class, LintSeverity.WARNING),
            new TypedField(BoundedContextEntity.class, "readModelIds", ReadModelEntity.class, LintSeverity.WARNING),
            new TypedField(BoundedContextEntity.class, "applicationEventIds", ApplicationEventEntity.class, LintSeverity.WARNING),
            new TypedField(ServiceEntity.class, "moduleIds", ModuleEntity.class, LintSeverity.ERROR),
            new TypedField(ServiceEntity.class, "gatewayIds", GatewayEntity.class, LintSeverity.ERROR),
            new TypedField(ModuleEntity.class, "boundedContextId", BoundedContextEntity.class, LintSeverity.ERROR),
            new TypedField(ProjectEntity.class, "serviceIds", ServiceEntity.class, LintSeverity.WARNING),
            new TypedField(AggregateEntity.class, "modelId", ModelEntity.class, LintSeverity.WARNING),
            new TypedField(EntityEntity.class, "modelId", ModelEntity.class, LintSeverity.WARNING),
            new TypedField(EntityEntity.class, "parentAggregateId", AggregateEntity.class, LintSeverity.WARNING),
            new TypedField(DomainEventEntity.class, "modelId", ModelEntity.class, LintSeverity.WARNING),
            new TypedField(ReadModelEntity.class, "modelId", ModelEntity.class, LintSeverity.WARNING),
            new TypedField(ReadModelEntity.class, "boundedContextId", BoundedContextEntity.class, LintSeverity.WARNING),
            new TypedField(QueryServiceEntity.class, "boundedContextId", BoundedContextEntity.class, LintSeverity.WARNING),
            new TypedField(UseCaseEntity.class, "inputModelId", ModelEntity.class, LintSeverity.WARNING),
            new TypedField(UseCaseEntity.class, "outputModelId", ModelEntity.class, LintSeverity.WARNING),
            new TypedField(ProjectionEntity.class, "readModelId", ReadModelEntity.class, LintSeverity.WARNING),
            new TypedField(SubscriptionEntity.class, "inputModelId", ModelEntity.class, LintSeverity.WARNING),
            new TypedField(ScheduledTriggerEntity.class, "useCaseId", UseCaseEntity.class, LintSeverity.WARNING));

    /** The same, for the steps of a use case (nested records, reported on their use case). */
    static final List<TypedField> TYPED_STEP_FIELDS = List.of(
            new TypedField(UseCaseStepEntity.class, "aggregateId", AggregateEntity.class, LintSeverity.WARNING),
            new TypedField(UseCaseStepEntity.class, "domainEventId", DomainEventEntity.class, LintSeverity.WARNING),
            new TypedField(UseCaseStepEntity.class, "applicationEventId", ApplicationEventEntity.class, LintSeverity.WARNING),
            new TypedField(UseCaseStepEntity.class, "useCaseId", UseCaseEntity.class, LintSeverity.WARNING),
            new TypedField(UseCaseStepEntity.class, "gatewayId", GatewayEntity.class, LintSeverity.WARNING),
            new TypedField(UseCaseStepEntity.class, "queryServiceId", QueryServiceEntity.class, LintSeverity.WARNING),
            new TypedField(UseCaseStepEntity.class, "changesAggregateIds", AggregateEntity.class, LintSeverity.WARNING));

    static List<LintFinding> typedReferences(java.util.Collection<?> elements) {
        var idsByType = new HashMap<Class<?>, Set<String>>();
        var typesById = new HashMap<String, Set<String>>();
        var nestedIds = new HashSet<String>();
        for (var element : elements) {
            if (element instanceof Identifiable identifiable && identifiable.id() != null) {
                idsByType.computeIfAbsent(element.getClass(), k -> new HashSet<>()).add(identifiable.id());
                typesById.computeIfAbsent(identifiable.id(), k -> new java.util.TreeSet<>()).add(label(element.getClass()));
            }
            nestedIds.addAll(CatalogReflection.ids(element));
        }

        var findings = new ArrayList<LintFinding>();
        for (var element : elements) {
            if (!(element instanceof Identifiable owner)) continue;
            for (var typed : TYPED_FIELDS) {
                if (typed.owner() != element.getClass()) continue;
                for (var id : idsOf(element, typed.field())) {
                    wrongType(typed, id, idsByType, typesById, nestedIds).ifPresent(problem -> findings.add(
                            new LintFinding("typed-reference", typed.severity(), label(element.getClass()),
                                    owner.id(), nameOf(element), "Field '" + typed.field() + "' " + problem)));
                }
            }
            if (element instanceof UseCaseEntity useCase && useCase.steps() != null) {
                for (var step : useCase.steps()) {
                    for (var typed : TYPED_STEP_FIELDS) {
                        for (var id : idsOf(step, typed.field())) {
                            wrongType(typed, id, idsByType, typesById, nestedIds).ifPresent(problem -> findings.add(
                                    new LintFinding("typed-reference", typed.severity(), "UseCase", useCase.id(),
                                            useCase.name(), "Step '" + step.id() + "' field '" + typed.field() + "' " + problem)));
                        }
                    }
                }
            }
        }
        return findings;
    }

    /** Why {@code id} is not acceptable in the field, or empty when it is (or is missing: referential-integrity's job). */
    private static java.util.Optional<String> wrongType(TypedField typed, String id,
                                                        Map<Class<?>, Set<String>> idsByType,
                                                        Map<String, Set<String>> typesById,
                                                        Set<String> nestedIds) {
        if (idsByType.getOrDefault(typed.target(), Set.of()).contains(id)) return java.util.Optional.empty();
        var actual = typesById.get(id);
        if (actual == null && !nestedIds.contains(id)) return java.util.Optional.empty();
        var what = actual != null ? article(String.join("/", actual)) : "a nested element (a step, field or operation)";
        return java.util.Optional.of("references '" + id + "', which is " + what + ", not " + article(label(typed.target()))
                + " — put the id of " + article(label(typed.target())) + " here ("
                + directory(typed.target()) + "/).");
    }

    // --- context-membership ------------------------------------------------------------------

    /** The element types a bounded context owns through a list, and that list. */
    static final Map<Class<?>, Function<BoundedContextEntity, List<String>>> OWNED_BY_CONTEXT = owned();

    private static Map<Class<?>, Function<BoundedContextEntity, List<String>>> owned() {
        var map = new LinkedHashMap<Class<?>, Function<BoundedContextEntity, List<String>>>();
        map.put(AggregateEntity.class, BoundedContextEntity::aggregateIds);
        map.put(EntityEntity.class, BoundedContextEntity::entityIds);
        map.put(ValueObjectEntity.class, BoundedContextEntity::valueObjectIds);
        map.put(UseCaseEntity.class, BoundedContextEntity::useCaseIds);
        map.put(DomainEventEntity.class, BoundedContextEntity::domainEventIds);
        map.put(SubscriptionEntity.class, BoundedContextEntity::subscriptionIds);
        map.put(SagaEntity.class, BoundedContextEntity::sagaIds);
        map.put(ProjectionEntity.class, BoundedContextEntity::projectionIds);
        map.put(ScheduledTriggerEntity.class, BoundedContextEntity::scheduledTriggerIds);
        map.put(DomainServiceEntity.class, BoundedContextEntity::domainServiceIds);
        return map;
    }

    static List<LintFinding> contextMembership(java.util.Collection<?> elements) {
        var contexts = elements.stream().filter(BoundedContextEntity.class::isInstance)
                .map(BoundedContextEntity.class::cast).toList();
        // A value object may also hang from an aggregate (aggregate.valueObjectIds): the editor
        // treats that as ownership, so it is not an orphan even though no context lists it.
        var aggregateValueObjects = new HashSet<String>();
        elements.stream().filter(AggregateEntity.class::isInstance).map(AggregateEntity.class::cast)
                .forEach(a -> aggregateValueObjects.addAll(a.valueObjectIds()));
        var findings = new ArrayList<LintFinding>();
        for (var element : elements) {
            if (element instanceof ValueObjectEntity vo && aggregateValueObjects.contains(vo.id())
                    && contexts.stream().noneMatch(c -> c.valueObjectIds() != null && c.valueObjectIds().contains(vo.id()))) {
                continue;
            }
            var list = OWNED_BY_CONTEXT.get(element.getClass());
            if (list == null || !(element instanceof Identifiable identifiable)) continue;
            var owners = contexts.stream()
                    .filter(c -> list.apply(c) != null && list.apply(c).contains(identifiable.id()))
                    .map(c -> c.name() != null ? c.name() : c.id())
                    .toList();
            var field = fieldName(element.getClass());
            if (owners.size() > 1) {
                findings.add(new LintFinding("context-membership", LintSeverity.ERROR, label(element.getClass()),
                        identifiable.id(), nameOf(element),
                        "Listed in the " + field + " of " + owners.size() + " bounded contexts (" + String.join(", ", owners)
                                + ") — it would be generated once per context (duplicate tables, clashing custom"
                                + " files). An element belongs to one context: remove it from all lists but one."));
            } else if (owners.isEmpty() && element.getClass() != UseCaseEntity.class) {
                // use cases already have orphan-use-case
                findings.add(new LintFinding("context-membership", LintSeverity.WARNING, label(element.getClass()),
                        identifiable.id(), nameOf(element),
                        "Not listed in any bounded context's " + field + " — it will not be generated. Add '"
                                + identifiable.id() + "' to the " + field + " of the context that owns it."));
            }
        }
        return findings;
    }

    // --- java-type-name ----------------------------------------------------------------------

    /**
     * Aggregates and domain events become Java types under their raw name, so anything but a
     * Java identifier does not compile (ERROR). The other types are normalized on the way to a
     * class name, but not consistently everywhere (a subscription's action imports the use case
     * class under a different normalization than the one that names it), so a name that needs
     * normalizing is a WARNING.
     */
    static final Set<Class<?>> RAW_TYPE_NAMES = Set.of(AggregateEntity.class, DomainEventEntity.class);

    static final Set<Class<?>> TYPE_NAMED = Set.of(AggregateEntity.class, DomainEventEntity.class,
            EntityEntity.class, ValueObjectEntity.class, UseCaseEntity.class, SagaEntity.class,
            SubscriptionEntity.class, GatewayEntity.class, ProjectionEntity.class, ReadModelEntity.class,
            QueryServiceEntity.class, DomainServiceEntity.class, ScheduledTriggerEntity.class);

    static List<LintFinding> javaTypeNames(java.util.Collection<?> elements) {
        var findings = new ArrayList<LintFinding>();
        for (var element : elements) {
            if (!TYPE_NAMED.contains(element.getClass()) || !(element instanceof Identifiable identifiable)) continue;
            var name = nameOf(element);
            var raw = RAW_TYPE_NAMES.contains(element.getClass());
            var type = label(element.getClass());
            if (name == null || name.isBlank()) {
                findings.add(new LintFinding("java-type-name", raw ? LintSeverity.ERROR : LintSeverity.WARNING, type,
                        identifiable.id(), identifiable.id(),
                        "Has no name, and its generated classes are named after it. Give it a PascalCase name"
                                + " (e.g. '" + ConflictRules.typeName(identifiable.id()) + "')."));
            } else if (!isJavaTypeName(name)) {
                var suggestion = ConflictRules.typeName(name);
                findings.add(new LintFinding("java-type-name", raw ? LintSeverity.ERROR : LintSeverity.WARNING, type,
                        identifiable.id(), name,
                        "Name '" + name + "' is not a Java identifier, and the generated classes are named after it"
                                + (raw ? " as is — the code would not compile." : " (normalized inconsistently).")
                                + " Use '" + suggestion + "' and put the readable text in title."));
            }
        }
        return findings;
    }

    // --- unsafe-name -------------------------------------------------------------------------

    /**
     * Names and ids end up in the names of generated files and folders, so a path separator, a
     * {@code ..} or a control character in one is an ERROR — for every element type, and generation
     * refuses the model until it is fixed.
     */
    static final Set<String> FREE_TEXT_NAMES = Set.of("DecisionEntity", "NoteEntity", "KpiEntity",
            "DiagramEntity", "DiagramNodeEntity", "DiagramEdgeEntity", "ArchimateElementEntity",
            "ArchimateRelationEntity", "AreaEntity", "BddScenarioEntity", "RequirementEntity", "HlaEntity", "FunctionalAnalysisEntity", "WorkshopEntity", "StoryEntity", "SystemEntity");

    public static List<LintFinding> unsafeNames(java.util.Collection<?> elements) {
        var findings = new ArrayList<LintFinding>();
        for (var element : elements) {
            if (!(element instanceof Identifiable identifiable)) continue;
            // documentation-only elements keep free text in their names; their ids still name files
            var freeText = FREE_TEXT_NAMES.contains(element.getClass().getSimpleName());
            var name = freeText ? null : nameOf(element);
            String problem = null;
            for (var value : java.util.Arrays.asList(identifiable.id(), name)) {
                if (value != null && !isNameSafe(value)) {
                    problem = "'" + printable(value) + "' contains a path separator, '..', a control character or one of "
                            + UNSAFE_NAME_CHARACTERS + ", and it becomes file names and code";
                    break;
                }
            }
            if (problem == null && !freeText) problem = nestedProblem(MAPPER.valueToTree(element), "", true);
            if (problem == null) problem = valueProblem(MAPPER.valueToTree(element), "");
            if (problem != null) {
                findings.add(new LintFinding("unsafe-name", LintSeverity.ERROR, label(element.getClass()),
                        identifiable.id(), name != null ? name : identifiable.id(),
                        problem + ": the model is not generated until it is an identifier (put the readable text"
                                + " in title, label or description)."));
            }
        }
        return findings;
    }

    /** Characters a name may never hold: they end a literal, a comment, a markup tag or a shell word. */
    static final String UNSAFE_NAME_CHARACTERS = "\" ' ` $ { } < > ; | & # * % = ! ? [ ] ^ ~ \\";

    private static final com.fasterxml.jackson.databind.ObjectMapper MAPPER = new com.fasterxml.jackson.databind.ObjectMapper()
            .findAndRegisterModules();

    /** Free text nested in an element (relations of a context map) — not names of anything generated. */
    private static final Set<String> FREE_TEXT_SUBTREES = Set.of("contextMap", "decisions", "notes");

    /** References to fields: they become getters and properties, so they are plain identifiers. */
    private static final Set<String> FIELD_REFERENCE_SUBTREES = Set.of("templateFields");

    /**
     * Names nested inside an element (fields, steps, enum values, columns…) become identifiers,
     * getters and labels' keys: letters, digits, '_', '-' and spaces only.
     */
    private static String nestedProblem(com.fasterxml.jackson.databind.JsonNode node, String path, boolean top) {
        if (node.isObject()) {
            var names = node.fieldNames();
            while (names.hasNext()) {
                var key = names.next();
                var value = node.get(key);
                if (FREE_TEXT_SUBTREES.contains(key)) continue;
                if (FIELD_REFERENCE_SUBTREES.contains(key) && value.isObject()) {
                    var refs = value.fields();
                    while (refs.hasNext()) {
                        var ref = refs.next();
                        if (ref.getValue().isTextual() && !ref.getValue().asText().isEmpty()
                                && !isJavaIdentifier(ref.getValue().asText())) {
                            return path + key + "." + ref.getKey() + " '" + printable(ref.getValue().asText())
                                    + "' is not a field name";
                        }
                    }
                    continue;
                }
                // an external system's table is named as its database names it (schema.table): a SQL identifier
                if ("name".equals(key) && value.isTextual() && path.matches("(?:.*\\.)?tables\\[\\d+\\]\\.")) {
                    if (!SQL_IDENTIFIER.matcher(value.asText()).matches()) {
                        return path + key + " '" + printable(value.asText()) + "' is not a table name (letters, digits and _, optionally schema.table)";
                    }
                    continue;
                }
                // a permission is called what it lets somebody do: orders.cancel
                if ("name".equals(key) && value.isTextual() && path.matches("permissionCatalog\\.permissions\\[\\d+\\]\\.")
                        && value.asText().matches(io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions.PermissionModel.NAME)) continue;
                if (!top && ("name".equals(key) || "id".equals(key)) && value.isTextual() && !isNestedNameSafe(value.asText())) {
                    return path + key + " '" + printable(value.asText()) + "' may only hold letters, digits, '_', '-' and spaces";
                }
                var problem = nestedProblem(value, path + key + ".", false);
                if (problem != null) return problem;
            }
        } else if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                var problem = nestedProblem(node.get(i), path.isEmpty() ? "" : path.substring(0, path.length() - 1) + "[" + i + "].", false);
                if (problem != null) return problem;
            }
        }
        return null;
    }

    /**
     * Configuration values the generator writes verbatim into YAML, scripts and manifests (URLs,
     * hosts, paths, images, topics, realms, Kubernetes sizes and probes, Terraform settings…): one
     * token of URL-safe characters, never a line break, a quote or a shell metacharacter.
     */
    static final java.util.regex.Pattern CONFIG_VALUE_KEY = java.util.regex.Pattern.compile(
            "(?i).*(url|uri|issuer|host|hosts|path|probe|image|topic|realm|namespace|domain|envname|systemuser|clientid|version)"
                    + "|kubernetes.*|terraform.*|ingressclass|definitionshash");

    /** Where the generator reads or writes on this machine (checked as paths elsewhere), and secrets: not config values. */
    static final java.util.regex.Pattern LOCAL_PATH_KEY = java.util.regex.Pattern.compile(
            "(?i)(output|source|target|indexHtml|frontendComponent|dsl)Path|kubernetesToken|kubernetesCertificateAuthorityData");

    static final java.util.regex.Pattern CONFIG_VALUE = java.util.regex.Pattern.compile("[A-Za-z0-9._~:/?=+@,%{}\\-]*");

    /** A cron expression: Spring's six fields (or a macro), nothing Spring would evaluate. */
    static final java.util.regex.Pattern CRON = java.util.regex.Pattern.compile("[0-9A-Za-z*/,?#@ \\-]{1,120}");
    /** A time zone id: what java.time accepts, nothing else. */
    static final java.util.regex.Pattern ZONE = java.util.regex.Pattern.compile("[A-Za-z0-9_/+:\\-]{1,64}");
    /** A table name written into SQL: an identifier, optionally schema-qualified. */
    static final java.util.regex.Pattern SQL_IDENTIFIER = java.util.regex.Pattern.compile("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)?");

    /** Cron expressions and zones reach Spring's annotation resolver; external table names reach SQL text. */
    static String expressionValueProblem(String path, String key, String value) {
        if (key.equals("cronExpression")) {
            if (!CRON.matcher(value).matches() || value.contains("#{")
                    || !org.springframework.scheduling.support.CronExpression.isValidExpression(value)) {
                return path + key + " '" + printable(value) + "' is not a cron expression (six fields, e.g. 0 0 2 * * *, or a macro like @daily)";
            }
        }
        if (key.equals("timezone")) {
            boolean valid;
            try {
                java.time.ZoneId.of(value);
                valid = ZONE.matcher(value).matches();
            } catch (java.time.DateTimeException e) {
                valid = false;
            }
            if (!valid) {
                return path + key + " '" + printable(value) + "' is not a time zone id (e.g. Europe/Madrid, UTC)";
            }
        }
        if (key.equals("name") && path.endsWith("tables.") && !SQL_IDENTIFIER.matcher(value).matches()) {
            return path + key + " '" + printable(value) + "' is not a table name (letters, digits and _, optionally schema.table)";
        }
        return null;
    }

    private static String valueProblem(com.fasterxml.jackson.databind.JsonNode node, String path) {
        if (node.isObject()) {
            var fields = node.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                var key = field.getKey();
                var value = field.getValue();
                if (FREE_TEXT_SUBTREES.contains(key)) continue;
                // values the generated code hands to Spring as expressions or to the database as SQL
                if (value.isTextual() && !value.asText().isEmpty()) {
                    var expressionProblem = expressionValueProblem(path, key, value.asText());
                    if (expressionProblem != null) return expressionProblem;
                }
                if (CONFIG_VALUE_KEY.matcher(key).matches() && !LOCAL_PATH_KEY.matcher(key).matches()) {
                    for (var v : value.isArray() ? iterable(value) : List.of(value)) {
                        if (v.isTextual() && !CONFIG_VALUE.matcher(v.asText()).matches()) {
                            return path + key + " '" + printable(v.asText()) + "' is not a single URL-safe token"
                                    + " (letters, digits and . _ ~ : / ? = + @ , % { } -)";
                        }
                    }
                    continue;
                }
                var problem = valueProblem(value, path + key + ".");
                if (problem != null) return problem;
            }
        } else if (node.isArray()) {
            for (var child : node) {
                var problem = valueProblem(child, path);
                if (problem != null) return problem;
            }
        }
        return null;
    }

    private static List<com.fasterxml.jackson.databind.JsonNode> iterable(com.fasterxml.jackson.databind.JsonNode array) {
        var out = new ArrayList<com.fasterxml.jackson.databind.JsonNode>();
        array.forEach(out::add);
        return out;
    }

    /** No path separators, no parent-folder step, no control characters. */
    public static boolean isPathSafe(String value) {
        if (value.contains("/") || value.contains("\\") || value.contains("..")) return false;
        for (int i = 0; i < value.length(); i++) {
            if (Character.isISOControl(value.charAt(i))) return false;
        }
        return true;
    }

    /** Path-safe, no line or paragraph separators, and none of {@link #UNSAFE_NAME_CHARACTERS}. */
    public static boolean isNameSafe(String value) {
        if (!isPathSafe(value)) return false;
        for (int i = 0; i < value.length(); i++) {
            var c = value.charAt(i);
            if (c == '\u2028' || c == '\u2029' || c == '\u0085' || "\"'`${}<>;|&#*%=!?[]^~".indexOf(c) >= 0) return false;
        }
        return true;
    }

    static boolean isNestedNameSafe(String value) {
        for (int i = 0; i < value.length(); i++) {
            var c = value.charAt(i);
            if (!Character.isLetterOrDigit(c) && c != '_' && c != '-' && c != ' ') return false;
        }
        return true;
    }

    static boolean isJavaIdentifier(String value) {
        return isJavaTypeName(value);
    }

    private static String printable(String value) {
        var out = new StringBuilder();
        value.codePoints().forEach(c -> out.append(Character.isISOControl(c) ? "\\u" + String.format("%04x", c) : Character.toString(c)));
        return out.toString();
    }

    static boolean isJavaTypeName(String name) {
        if (name.isEmpty() || !Character.isJavaIdentifierStart(name.charAt(0))) return false;
        for (int i = 1; i < name.length(); i++) {
            if (!Character.isJavaIdentifierPart(name.charAt(i))) return false;
        }
        return !ConflictRules.JAVA_KEYWORDS.contains(name);
    }

    // --- legacy-orchestration ----------------------------------------------------------------

    static List<LintFinding> legacyOrchestration(java.util.Collection<?> elements) {
        var findings = new ArrayList<LintFinding>();
        for (var element : elements) {
            if (element instanceof SagaEntity saga) {
                findings.add(new LintFinding("legacy-orchestration", LintSeverity.WARNING, "Saga", saga.id(), saga.name(),
                        "Sagas are legacy: express it as a Workflow — one step per action with targetUseCaseId, its"
                                + " undo in compensationUseCaseId, the order in dependsOnStepIds. The steps call use cases,"
                                + " never aggregates directly."));
            } else if (element instanceof ProcessEntity process) {
                findings.add(new LintFinding("legacy-orchestration", LintSeverity.WARNING, "Process", process.id(), process.name(),
                        "Processes are legacy: express it as a Workflow — automated steps with targetUseCaseId,"
                                + " human steps with roleId, deadline and formPageId."));
            }
        }
        return findings;
    }

    // --- mapping-transform / mapping-embedded-code -------------------------------------------

    static List<LintFinding> mappingTransforms(java.util.Collection<?> elements) {
        var findings = new ArrayList<LintFinding>();
        var models = new java.util.HashMap<String, io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity>();
        for (var element : elements) {
            if (element instanceof io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity model) {
                models.put(model.id(), model);
            }
        }
        for (var element : elements) {
            if (!(element instanceof io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingEntity mapping)
                    || mapping.rules() == null) continue;
            var source = models.get(mapping.sourceModelId());
            var target = models.get(mapping.targetModelId());
            var sourceFields = source == null || source.fields() == null
                    ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity>of() : source.fields();
            var targetFields = target == null || target.fields() == null
                    ? List.<io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity>of() : target.fields();
            for (var rule : mapping.rules()) {
                var sf = sourceFields.stream().filter(f -> f.id() != null && f.id().equals(rule.sourceFieldId())).findFirst().orElse(null);
                var tf = targetFields.stream().filter(f -> f.id() != null && f.id().equals(rule.targetFieldId())).findFirst().orElse(null);
                var where = "Rule '" + rule.id() + "'" + (tf != null ? " (→ " + tf.name() + ")" : "") + ": ";
                // paths through nested models: every step must exist, and only models can be entered
                if (rule.sourcePath() != null && !rule.sourcePath().isBlank() && source != null) {
                    var resolved = io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.MappingPaths
                            .resolve(source, rule.sourcePath(), models);
                    if (resolved.error() != null) {
                        findings.add(new LintFinding("mapping-transform", LintSeverity.ERROR, "ModelMapping", mapping.id(),
                                mapping.name(), where + "sourcePath '" + rule.sourcePath() + "': " + resolved.error()));
                    } else {
                        sf = resolved.resolved().get().leaf();
                    }
                }
                if (rule.targetPath() != null && !rule.targetPath().isBlank() && target != null) {
                    var resolved = io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.MappingPaths
                            .resolve(target, rule.targetPath(), models);
                    if (resolved.error() != null) {
                        findings.add(new LintFinding("mapping-transform", LintSeverity.ERROR, "ModelMapping", mapping.id(),
                                mapping.name(), where + "targetPath '" + rule.targetPath() + "': " + resolved.error()));
                    } else {
                        tf = resolved.resolved().get().leaf();
                        where = "Rule '" + rule.id() + "' (→ " + rule.targetPath() + "): ";
                    }
                }
                if (rule.expressions() == null) continue;
                final var sfFinal = sf;
                final var tfFinal = tf;
                final var whereFinal = where;
                for (var e : rule.expressions()) {
                    if (e.transform() != null) {
                        io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.MappingTransforms
                                .problem(e.transform(), e.argument(), sfFinal, tfFinal == null ? null : tfFinal.type(), sourceFields)
                                .ifPresent(problem -> findings.add(new LintFinding("mapping-transform", LintSeverity.ERROR,
                                        "ModelMapping", mapping.id(), mapping.name(), whereFinal + problem)));
                    }
                    var code = new ArrayList<String>();
                    if (e.inputExpression() != null && !e.inputExpression().isBlank()) code.add("inputExpression");
                    if (e.transform() == null && e.outputExpression() != null && !e.outputExpression().isBlank()) code.add("outputExpression");
                    if (!code.isEmpty()) {
                        findings.add(new LintFinding("mapping-embedded-code", LintSeverity.WARNING, "ModelMapping", mapping.id(),
                                mapping.name(), where + String.join(" and ", code) + " is Java written into the model: it ties it"
                                        + " to one language and runs whatever it says. Prefer a transform of the catalog (FORMAT_DATE,"
                                        + " PARSE_DATE, SCALE, TEMPLATE, CONSTANT, DEFAULT, UPPER, LOWER, TRIM) with its argument."));
                    }
                }
            }
        }
        return findings;
    }

    // --- helpers -----------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private static List<String> idsOf(Object record, String field) {
        try {
            var value = record.getClass().getMethod(field).invoke(record);
            if (value instanceof String s) return s.isBlank() ? List.of() : List.of(s);
            if (value instanceof List<?> list) {
                return ((List<Object>) list).stream().filter(String.class::isInstance).map(String.class::cast)
                        .filter(s -> !s.isBlank()).toList();
            }
            return List.of();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("No field " + field + " on " + record.getClass().getSimpleName(), e);
        }
    }

    private static String nameOf(Object element) {
        try {
            var value = element.getClass().getMethod("name").invoke(element);
            return value instanceof String s ? s : null;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** "AggregateEntity" → "Aggregate"; "EntityEntity" → "Entity". */
    static String label(Class<?> type) {
        var simple = type.getSimpleName();
        return simple.endsWith("Entity") && simple.length() > "Entity".length()
                ? simple.substring(0, simple.length() - "Entity".length()) : simple;
    }

    private static String article(String label) {
        return "AEIO".indexOf(label.charAt(0)) >= 0 ? "an " + label : "a " + label;
    }

    /** The store directory of a type: "Aggregate" → "aggregates", "Entity" → "entities". */
    private static String directory(Class<?> type) {
        var label = label(type);
        var camel = Character.toLowerCase(label.charAt(0)) + label.substring(1);
        var consonantY = camel.length() > 1 && camel.endsWith("y") && "aeiou".indexOf(camel.charAt(camel.length() - 2)) < 0;
        return consonantY ? camel.substring(0, camel.length() - 1) + "ies" : camel + "s";
    }

    private static String fieldName(Class<?> type) {
        var dir = directory(type);
        return (dir.endsWith("ies") ? dir.substring(0, dir.length() - 3) + "y" : dir.substring(0, dir.length() - 1)) + "Ids";
    }
}
