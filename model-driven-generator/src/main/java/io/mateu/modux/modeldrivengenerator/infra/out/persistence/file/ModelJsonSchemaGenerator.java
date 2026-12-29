package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.victools.jsonschema.generator.Option;
import com.github.victools.jsonschema.generator.OptionPreset;
import com.github.victools.jsonschema.generator.SchemaGenerator;
import com.github.victools.jsonschema.generator.SchemaGeneratorConfigBuilder;
import com.github.victools.jsonschema.generator.SchemaVersion;
import com.github.victools.jsonschema.module.jackson.JacksonModule;
import org.springframework.stereotype.Service;

/**
 * Generates the JSON schema for the model store (or any single element type). The schema powers
 * IDE autocomplete/validation on the YAML store ({@code # yaml-language-server: $schema=...}) and
 * the MCP {@code get_element_schema} tool, so both humans and agents author against one contract.
 *
 * <p>Beyond the raw structure, the schema encodes the authoring rules that used to live only in
 * the linter's head: {@code id} is required wherever it exists, id-shaped fields ({@code id},
 * {@code *Id}, {@code *Ids}) carry a pattern that rejects whitespace and exotic characters, and
 * reference fields are documented as such — so most mistakes surface while typing, not at
 * generation time.
 */
@Service
public class ModelJsonSchemaGenerator {

    /** What an id may look like: no spaces/quotes; kebab-case recommended, legacy camel/UPPER kept valid. */
    static final String ID_PATTERN = "^[A-Za-z0-9][A-Za-z0-9._-]*$";

    private final SchemaGenerator generator;

    public ModelJsonSchemaGenerator() {
        var configBuilder = new SchemaGeneratorConfigBuilder(
                SchemaVersion.DRAFT_2020_12, OptionPreset.PLAIN_JSON)
                .with(new JacksonModule())
                .with(Option.FORBIDDEN_ADDITIONAL_PROPERTIES_BY_DEFAULT)
                .with(Option.DEFINITIONS_FOR_ALL_OBJECTS);
        // id is required exactly where the element is addressable (Identifiable); field-like
        // records (e.g. ModelFieldEntity) are name-identified and legitimately omit it
        configBuilder.forFields()
                .withRequiredCheck(field -> {
                    if (field.isFakeContainerItemScope()) return false;
                    var declaring = field.getDeclaringType().getErasedType();
                    if (declaring.equals(IntegrationPolicyEntity.class)) return !"runbook".equals(field.getName());
                    return "id".equals(field.getName())
                            && io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable.class.isAssignableFrom(declaring);
                })
                .withStringPatternResolver(field -> {
                    if (!field.getType().getErasedType().equals(String.class)) {
                        return null;
                    }
                    var name = field.getName();
                    if (field.getDeclaringType().getErasedType().equals(IntegrationPolicyEntity.class)) {
                        return switch (name) {
                            case "integrationId" -> "^[A-Za-z][A-Za-z0-9_.-]{0,119}$";
                            case "version" -> "^[A-Za-z0-9][A-Za-z0-9._+-]{0,63}$";
                            default -> null;
                        };
                    }
                    return "id".equals(name) || name.endsWith("Id") || name.endsWith("Ids")
                            ? ID_PATTERN : null;
                })
                .withDescriptionResolver(ModelJsonSchemaGenerator::describe)
                .withInstanceAttributeOverride((node, field, context) -> {
                    if (field.getDeclaringType().getErasedType().equals(IntegrationPolicyEntity.class)) {
                        switch (field.getName()) {
                            case "sloMs" -> node.put("minimum", 1).put("maximum", 86_400_000);
                            case "owner", "source", "target" -> node.put("minLength", 1).put("maxLength", 120);
                            case "runbook" -> node.put("maxLength", 160);
                        }
                    }
                    var values = field.isFakeContainerItemScope() ? null : KNOWN_VALUES.get(
                            field.getDeclaringType().getErasedType().getSimpleName() + "." + field.getName());
                    if (values != null) {
                        var examples = node.putArray("examples");
                        for (var value : values.getEnumConstants()) {
                            examples.add(((Enum<?>) value).name());
                        }
                    }
                });
        generator = new SchemaGenerator(configBuilder.build());
    }

    /**
     * Text fields the generator reads as one of a closed list. They are published as
     * {@code examples}, not as {@code enum}, so a store that already holds something else still
     * validates.
     */
    private static final java.util.Map<String, Class<? extends Enum<?>>> KNOWN_VALUES = java.util.Map.of(
            "UseCaseEntity.restHttpMethod", io.mateu.modux.modeldrivengenerator.domain.aggregates.usecase.vo.HttpMethod.class,
            "ProjectEnvironmentConfigEntity.environment", io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.ProjectEnvironment.class,
            "ContextMapRelationEntity.type", io.mateu.modux.modeldrivengenerator.domain.aggregates.project.vo.ContextMapRelationType.class,
            "PageTriggerEntity.type", io.mateu.modux.modeldrivengenerator.domain.aggregates.page.vo.PageTriggerType.class,
            "PageRuleEntity.action", io.mateu.modux.modeldrivengenerator.domain.aggregates.page.vo.PageRuleAction.class,
            "PageRuleEntity.fieldAttribute", io.mateu.modux.modeldrivengenerator.domain.aggregates.page.vo.PageRuleFieldAttribute.class,
            "PageRuleEntity.result", io.mateu.modux.modeldrivengenerator.domain.aggregates.page.vo.PageRuleResult.class,
            "PageFieldConfigEntity.stereotype", io.mateu.modux.modeldrivengenerator.domain.aggregates.page.vo.PageFieldStereotype.class,
            "BusinessRuleActionEntity.type", io.mateu.modux.modeldrivengenerator.domain.aggregates.businessrule.vo.BusinessRuleActionType.class,
            "OperationEntity.type", io.mateu.modux.modeldrivengenerator.domain.aggregates.operation.vo.OperationType.class);

    private static String describe(com.github.victools.jsonschema.generator.FieldScope field) {
        if (field.isFakeContainerItemScope()) {
            return null;
        }
        var name = field.getName();
        if (field.getDeclaringType().getErasedType().equals(AllData.class)) {
            return STORE_SECTIONS.get(name);
        }
        if ("id".equals(name)) {
            return "Unique id of this element in the model; other elements reference it via *Id fields. "
                    + "No spaces (kebab-case recommended).";
        }
        if (field.getDeclaringType().getErasedType().equals(IntegrationPolicyEntity.class)
                && "integrationId".equals(name)) {
            return "Stable Integration Hub identifier shared with the telemetry agent.";
        }
        if (LEGACY_FIELDS.containsKey(name)) {
            return LEGACY_FIELDS.get(name);
        }
        if (name.endsWith("Ids") && name.length() > 3) {
            return "References to existing " + referenceTarget(name.substring(0, name.length() - 3))
                    + " ids (referential integrity is checked by the linter).";
        }
        if (name.endsWith("Id") && name.length() > 2) {
            return "Reference to an existing " + referenceTarget(name.substring(0, name.length() - 2))
                    + " id (referential integrity is checked by the linter).";
        }
        return null;
    }

    private static String referenceTarget(String base) {
        if ("approvalRole".equals(base)) return "'role'";
        return "'" + base + "'";
    }

    /**
     * Fields whose name matches the {@code *Id} reference convention but which point at nothing in
     * the model, so the convention would describe a rule that does not exist. The schema is what
     * an agent reads before writing a model (§3.1); advertising a target that is not there is how
     * it gets talked into inventing one.
     */
    private static final java.util.Map<String, String> LEGACY_FIELDS = java.util.Map.of(
            "referencedRepositoryId",
            "LEGACY: the id this reference had in ~/.modux/repositories.yaml, before coordinates"
                    + " were versioned with the model. Do not write it — use 'referencedProject'."
                    + " It is migrated away on load when that registry is still around.");

    /** One-line hover docs for the top-level sections of the store. */
    private static final java.util.Map<String, String> STORE_SECTIONS = java.util.Map.ofEntries(
            java.util.Map.entry("projects", "Deliverable systems: output path, package, services, tenancy, external systems, context map."),
            java.util.Map.entry("services", "Microservices of a project; each deploys modules (the buildable units of the bounded contexts)."),
            java.util.Map.entry("boundedContexts", "Bounded contexts: the unit that owns aggregates, use cases and the published language."),
            java.util.Map.entry("modules", "Buildable units of a bounded context: every context is born with its MAIN module (undistributed elements live there); services deploy modules."),
            java.util.Map.entry("aggregates", "DDD aggregate roots: operations, invariants, lifecycle, persistence and event sourcing."),
            java.util.Map.entry("entities", "Domain entities that live inside an aggregate boundary."),
            java.util.Map.entry("valueObjects", "Immutable typed wrappers (e.g. BookingId, Email) used by models and aggregates."),
            java.util.Map.entry("invariants", "Reusable invariant definitions referenced by aggregates."),
            java.util.Map.entry("domainEvents", "Events emitted by aggregates inside the bounded context."),
            java.util.Map.entry("useCases", "Application services: the commands/queries the system exposes."),
            java.util.Map.entry("models", "Data shapes (fields + validations) backing aggregates, DTOs and read models."),
            java.util.Map.entry("gateways", "Outbound ports to external services, with circuit breakers and rate limits."),
            java.util.Map.entry("modelMappings", "Field-level mappings between models (e.g. DTO ↔ domain)."),
            java.util.Map.entry("sagas", "Multi-step workflows with compensation (orchestration or choreography)."),
            java.util.Map.entry("projections", "Event handlers that maintain denormalized read models."),
            java.util.Map.entry("subscriptions", "Message handlers with filtering, retry and DLQ policies."),
            java.util.Map.entry("scheduledTriggers", "Cron-based tasks that invoke use cases."),
            java.util.Map.entry("businessRules", "Declarative condition/action rules evaluated by the runtime."),
            java.util.Map.entry("roles", "RBAC role definitions."),
            java.util.Map.entry("pages", "UI pages (CRUD, wizards) generated for the application."),
            java.util.Map.entry("uiAdapters", "Bindings between pages and use cases."),
            java.util.Map.entry("uiShells", "Application shells: menus aggregating pages across bounded contexts."),
            java.util.Map.entry("components", "Reusable UI components."),
            java.util.Map.entry("bddScenarios", "Given/when/then scenarios of a bounded context: each one is a pending test of the developer-owned module."),
            java.util.Map.entry("enums", "Enumerated types shared by models."),
            java.util.Map.entry("queryServices", "Read-side services exposing query operations."),
            java.util.Map.entry("integrationEvents", "Events published across context boundaries (with DLQ/versioning concerns)."),
            java.util.Map.entry("readModels", "Denormalized views kept by projections."),
            java.util.Map.entry("flows", "Intent layer: one line of intent (materializes/triggers/notifies/orchestrates) expanded into structure."),
            java.util.Map.entry("processes", "Intent layer: human/automated step lists expanded into sagas, worklists and deadlines."),
            java.util.Map.entry("decisions", "Architecture decision records (ADRs); elements trace to them via decisionIds. supersedesDecisionIds: the decisions this one takes the place of; once this one is accepted they are superseded, whatever their status says. rules: what the model keeps to while the decision is ACCEPTED (modux:validate fails otherwise): kind NO_CALLS, NO_DEPENDENCY or ONLY_FROM between fromIds and toIds (contexts, services or external systems)."),
            java.util.Map.entry("views", "Named slices of the model for focused work and partial generation."),
            java.util.Map.entry("interactions", "Sequence scenarios: ordered message chains between catalog participants (actor/page/use case/aggregate/…). Intent + documentation + verification; no runtime component is generated."),
            java.util.Map.entry("codeTables", "Code tables: lists of codes the business configures (code, description, active, sequence, optional scope, extra fields); each one a table, its CRUD screen and GET /lov/{name}."),
            java.util.Map.entry("contentTypes", "Kinds of content the business keeps (a contract, a photo, a video): what is accepted, who sees it, how it may be shared. A file field holds one with contentTypeId."),
            java.util.Map.entry("contentStores", "Where contents are kept, by name; each deployment environment says what stands behind it (environments[].contentStores)."),
            java.util.Map.entry("domains", "Domains the system lives in and the DNS records no deploy creates (mail, verifications). modux:dns compares and adds them; it never touches a record modux did not create."),
            java.util.Map.entry("featureSwitches", "Feature switches: functions, parameters and settings set per level (global, group, unit, user) on a settings screen; read by rules as feature('key') and by fields as visibleWhen / requiredWhen."),
            java.util.Map.entry("requirements", "What the system has to do (FUNCTIONAL) or how well (NON_FUNCTIONAL), and what resolves it (resolvedByIds). Generates no code."),
            java.util.Map.entry("systems", "Our systems seen from outside, and their parts (parentSystemId): the outer levels of C4. Generates no code."),
            java.util.Map.entry("workshops", "EventStorming workshops: notes in the order things happen, sketches until elementId says which element each became. Generates no code."),
            java.util.Map.entry("stories", "Domain stories: notes (who and what) and sentences in the order they are told, sketches until elementId says which element each became. Generates no code."),
            java.util.Map.entry("hlas", "High-level designs: how the analyses in analysisIds are answered, told over views (view: the file of each one, from the project folder) with the decisions behind it. Documentation only: mvn modux:hla writes docs/hla/."),
            java.util.Map.entry("functionalAnalyses", "Functional analyses: an objective, its requirements and its use cases. modux:af writes their documents, with what resolves each requirement."));

    /** Schema for a single element type (e.g. {@link AggregateEntity}). */
    public JsonNode schemaFor(Class<?> type) {
        return generator.generateSchema(type);
    }

    /** Schema for the whole store. */
    public JsonNode fullSchema() {
        return schemaFor(AllData.class);
    }
}
