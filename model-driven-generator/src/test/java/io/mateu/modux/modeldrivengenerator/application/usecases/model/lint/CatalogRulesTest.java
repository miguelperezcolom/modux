package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.usecase.vo.UseCaseStepType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DomainEventEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModuleEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProcessEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SagaEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseStepEntity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The catalog-wide rules: what the generator assumed and nothing checked (docs/ontology, AX-101,
 * AX-105, AX-106, AX-214). Each test is one way a hand- or AI-edited model used to pass validate
 * and then break — or silently shrink — at generation.
 */
class CatalogRulesTest {

    /** Builds a model record through its canonical constructor: named components set, the rest empty. */
    static <T extends Record> T rec(Class<T> type, Map<String, Object> values) {
        try {
            var components = type.getRecordComponents();
            var types = new Class<?>[components.length];
            var args = new Object[components.length];
            for (int i = 0; i < components.length; i++) {
                types[i] = components[i].getType();
                var value = values.get(components[i].getName());
                if (value == null && types[i].isPrimitive()) {
                    value = types[i] == boolean.class ? (Object) false
                            : java.lang.reflect.Array.get(java.lang.reflect.Array.newInstance(types[i], 1), 0);
                }
                args[i] = value;
            }
            return type.getDeclaredConstructor(types).newInstance(args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static BoundedContextEntity context(String id, Map<String, Object> lists) {
        var builder = BoundedContextEntity.builder().id(id).name(id);
        if (lists.containsKey("aggregateIds")) builder.aggregateIds(cast(lists.get("aggregateIds")));
        if (lists.containsKey("useCaseIds")) builder.useCaseIds(cast(lists.get("useCaseIds")));
        if (lists.containsKey("domainEventIds")) builder.domainEventIds(cast(lists.get("domainEventIds")));
        return builder.build();
    }

    @SuppressWarnings("unchecked")
    private static List<String> cast(Object o) {
        return (List<String>) o;
    }

    static AggregateEntity aggregate(String id, String name) {
        return rec(AggregateEntity.class, Map.of("id", id, "name", name, "modelId", "model-" + id));
    }

    static List<LintFinding> ofRule(List<LintFinding> findings, String rule) {
        return findings.stream().filter(f -> f.ruleId().equals(rule)).toList();
    }

    // --- typed-reference ---------------------------------------------------------------------

    @Test
    void anIdOfTheWrongTypeInAContextListIsAnError() {
        var useCase = rec(UseCaseEntity.class, Map.of("id", "uc-crear", "name", "CrearPedido"));
        var bc = context("bc-ventas", Map.of("aggregateIds", List.of("uc-crear"), "useCaseIds", List.of("uc-crear")));

        var findings = ofRule(CatalogRules.check(List.of(useCase, bc)), "typed-reference");

        assertThat(findings).singleElement().satisfies(f -> {
            assertThat(f.severity()).isEqualTo(LintSeverity.ERROR);
            assertThat(f.elementId()).isEqualTo("bc-ventas");
            assertThat(f.message()).contains("aggregateIds", "uc-crear", "a UseCase", "not an Aggregate", "aggregates/");
        });
    }

    @Test
    void anIdOfTheRightTypeIsFine_evenWhenItsModelSharesTheId() {
        var agg = rec(AggregateEntity.class, Map.of("id", "reserva", "name", "Reserva", "modelId", "reserva"));
        var model = rec(ModelEntity.class, Map.of("id", "reserva", "name", "Reserva"));
        var bc = context("bc", Map.of("aggregateIds", List.of("reserva")));

        assertThat(ofRule(CatalogRules.check(List.of(agg, model, bc)), "typed-reference")).isEmpty();
    }

    /** A missing id is referential-integrity's finding; reporting it twice would only be noise. */
    @Test
    void aMissingIdIsLeftToReferentialIntegrity() {
        var bc = context("bc", Map.of("aggregateIds", List.of("no-existe")));

        assertThat(ofRule(CatalogRules.check(List.of(bc)), "typed-reference")).isEmpty();
    }

    /** The referential check accepts nested ids too, so a step id in aggregateIds passed it. */
    @Test
    void aNestedIdInATopLevelListIsReported() {
        var step = rec(UseCaseStepEntity.class, Map.of("id", "step-1", "name", "s", "type", UseCaseStepType.Custom));
        var useCase = rec(UseCaseEntity.class, Map.of("id", "uc", "name", "Uc", "steps", List.of(step)));
        var bc = context("bc", Map.of("aggregateIds", List.of("step-1"), "useCaseIds", List.of("uc")));

        assertThat(ofRule(CatalogRules.check(List.of(useCase, bc)), "typed-reference"))
                .singleElement().satisfies(f -> assertThat(f.message()).contains("nested element"));
    }

    @Test
    void aStepPointingAtTheWrongTypeIsAWarningOnItsUseCase() {
        var agg = aggregate("agg-pedido", "Pedido");
        var step = rec(UseCaseStepEntity.class, Map.of("id", "s1", "name", "pub",
                "type", UseCaseStepType.PublishDomainEvent, "domainEventId", "agg-pedido"));
        var useCase = rec(UseCaseEntity.class, Map.of("id", "uc", "name", "Uc", "steps", List.of(step)));

        assertThat(ofRule(CatalogRules.check(List.of(agg, useCase)), "typed-reference"))
                .singleElement().satisfies(f -> {
                    assertThat(f.severity()).isEqualTo(LintSeverity.WARNING);
                    assertThat(f.elementId()).isEqualTo("uc");
                    assertThat(f.message()).contains("Step 's1'", "domainEventId", "not a DomainEvent");
                });
    }

    @Test
    void aServiceDeployingSomethingThatIsNotAModuleIsAnError() {
        var bc = context("bc", Map.of());
        var service = ServiceEntity.builder().id("svc").name("Svc").moduleIds(List.of("bc")).build();

        assertThat(ofRule(CatalogRules.check(List.of(bc, service)), "typed-reference"))
                .singleElement().satisfies(f -> {
                    assertThat(f.severity()).isEqualTo(LintSeverity.ERROR);
                    assertThat(f.message()).contains("moduleIds", "a BoundedContext", "not a Module", "modules/");
                });
    }

    // --- context-membership ------------------------------------------------------------------

    @Test
    void anAggregateNoContextListsIsAWarning() {
        var agg = aggregate("agg-x", "X");

        assertThat(ofRule(CatalogRules.check(List.of(agg, context("bc", Map.of()))), "context-membership"))
                .singleElement().satisfies(f -> {
                    assertThat(f.severity()).isEqualTo(LintSeverity.WARNING);
                    assertThat(f.message()).contains("aggregateIds", "will not be generated");
                });
    }

    @Test
    void anAggregateListedByTwoContextsIsAnError() {
        var agg = aggregate("agg-x", "X");
        var a = context("bc-a", Map.of("aggregateIds", List.of("agg-x")));
        var b = context("bc-b", Map.of("aggregateIds", List.of("agg-x")));

        assertThat(ofRule(CatalogRules.check(List.of(agg, a, b)), "context-membership"))
                .singleElement().satisfies(f -> {
                    assertThat(f.severity()).isEqualTo(LintSeverity.ERROR);
                    assertThat(f.message()).contains("bc-a", "bc-b");
                });
    }

    /** The editor lets an aggregate own its value objects (aggregate.valueObjectIds): not an orphan. */
    @Test
    void aValueObjectHangingFromAnAggregateIsNotAnOrphan() {
        var vo = rec(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ValueObjectEntity.class,
                Map.of("id", "vo-email", "name", "Email"));
        var agg = rec(AggregateEntity.class, Map.of("id", "agg-x", "name", "X", "valueObjectIds", List.of("vo-email")));
        var bc = context("bc", Map.of("aggregateIds", List.of("agg-x")));

        assertThat(ofRule(CatalogRules.check(List.of(vo, agg, bc)), "context-membership")).isEmpty();
    }

    /** An orphan use case is orphan-use-case's finding; only the double listing is reported here. */
    @Test
    void anOrphanUseCaseIsLeftToItsOwnRule() {
        var useCase = rec(UseCaseEntity.class, Map.of("id", "uc", "name", "Uc"));

        assertThat(ofRule(CatalogRules.check(List.of(useCase)), "context-membership")).isEmpty();
    }

    @Test
    void anElementListedOnceIsFine() {
        var agg = aggregate("agg-x", "X");
        var ev = rec(DomainEventEntity.class, Map.of("id", "ev", "name", "XCreado"));
        var bc = context("bc", Map.of("aggregateIds", List.of("agg-x"), "domainEventIds", List.of("ev")));

        assertThat(ofRule(CatalogRules.check(List.of(agg, ev, bc)), "context-membership")).isEmpty();
    }

    // --- java-type-name ----------------------------------------------------------------------

    @Test
    void anAggregateNameThatIsNotAJavaIdentifierIsAnError() {
        var agg = aggregate("agg-x", "Línea de pedido");

        assertThat(ofRule(CatalogRules.check(List.of(agg)), "java-type-name"))
                .singleElement().satisfies(f -> {
                    assertThat(f.severity()).isEqualTo(LintSeverity.ERROR);
                    assertThat(f.message()).contains("LíneaDePedido", "title");
                });
    }

    @Test
    void aUseCaseNameThatNeedsNormalizingIsAWarning() {
        var useCase = rec(UseCaseEntity.class, Map.of("id", "uc", "name", "crear-pedido"));

        assertThat(ofRule(CatalogRules.check(List.of(useCase)), "java-type-name"))
                .singleElement().satisfies(f -> assertThat(f.severity()).isEqualTo(LintSeverity.WARNING));
    }

    @Test
    void aDomainEventWithoutNameIsAnError() {
        var ev = rec(DomainEventEntity.class, Map.of("id", "ev-pedido-creado"));

        assertThat(ofRule(CatalogRules.check(List.of(ev)), "java-type-name"))
                .singleElement().satisfies(f -> {
                    assertThat(f.severity()).isEqualTo(LintSeverity.ERROR);
                    assertThat(f.message()).contains("EvPedidoCreado");
                });
    }

    @Test
    void identifiersAndKeywords() {
        assertThat(CatalogRules.isJavaTypeName("PedidoConfirmado")).isTrue();
        assertThat(CatalogRules.isJavaTypeName("Línea")).isTrue();
        assertThat(CatalogRules.isJavaTypeName("Pedido Confirmado")).isFalse();
        assertThat(CatalogRules.isJavaTypeName("1Pedido")).isFalse();
        assertThat(CatalogRules.isJavaTypeName("class")).isFalse();
    }

    // --- legacy-orchestration ----------------------------------------------------------------

    @Test
    void sagasAndProcessesAreLegacy() {
        var saga = rec(SagaEntity.class, Map.of("id", "saga-x", "name", "CheckoutSaga"));
        var process = rec(ProcessEntity.class, Map.of("id", "proc-x", "name", "Alta"));
        var module = ModuleEntity.builder().id("m").boundedContextId("bc").build();

        var findings = ofRule(CatalogRules.check(List.of(saga, process, module)), "legacy-orchestration");

        assertThat(findings).extracting(LintFinding::elementId).containsExactlyInAnyOrder("saga-x", "proc-x");
        assertThat(findings).allSatisfy(f -> {
            assertThat(f.severity()).isEqualTo(LintSeverity.WARNING);
            assertThat(f.message()).contains("Workflow");
        });
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"../../Outside", "a/b", "a\\b", "Tab\tName", ".."})
    void a_name_that_is_not_an_identifier_is_an_error_for_every_type(String name) {
        var findings = CatalogRules.unsafeNames(List.of(
                rec(AggregateEntity.class, Map.of("id", "agg", "name", name)),
                rec(UseCaseEntity.class, Map.of("id", "uc", "name", name)),
                rec(ServiceEntity.class, Map.of("id", "svc", "name", name))));
        assertThat(findings).hasSize(3).allMatch(f -> f.ruleId().equals("unsafe-name") && f.severity() == LintSeverity.ERROR);
        assertThat(CatalogRules.check(List.of(rec(UseCaseEntity.class, Map.of("id", "uc", "name", name)))))
                .anyMatch(f -> f.ruleId().equals("unsafe-name") && f.severity() == LintSeverity.ERROR);
    }

    @Test
    void ids_are_checked_too_and_plain_names_pass() {
        assertThat(CatalogRules.unsafeNames(List.of(rec(AggregateEntity.class, Map.of("id", "x/../y", "name", "Libro")))))
                .hasSize(1);
        assertThat(CatalogRules.unsafeNames(List.of(
                rec(AggregateEntity.class, Map.of("id", "agg-libro", "name", "Libro")),
                rec(UseCaseEntity.class, Map.of("id", "uc-1", "name", "Crear libro.v2"))))).isEmpty();
    }

    @Test
    void a_cron_expression_or_zone_spring_would_evaluate_and_a_table_name_that_is_not_an_identifier_are_errors() {
        var trigger = io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ScheduledTriggerEntity.class;
        assertThat(CatalogRules.unsafeNames(List.of(rec(trigger, Map.of("id", "st-1", "name", "Diario",
                "cronExpression", "#{T(java.lang.Runtime).getRuntime().exec('x')}"))))).hasSize(1);
        assertThat(CatalogRules.unsafeNames(List.of(rec(trigger, Map.of("id", "st-1", "name", "Diario",
                "cronExpression", "0 0 6 * * *}:${x"))))).hasSize(1);
        assertThat(CatalogRules.unsafeNames(List.of(rec(trigger, Map.of("id", "st-1", "name", "Diario",
                "cronExpression", "0 0 6 * * *", "timezone", "Europe/Madrid\")}"))))).hasSize(1);
        assertThat(CatalogRules.unsafeNames(List.of(rec(trigger, Map.of("id", "st-1", "name", "Diario",
                "cronExpression", "0 0 6 * * *", "timezone", "Europe/Madrid"))))).isEmpty();
        assertThat(CatalogRules.unsafeNames(List.of(rec(trigger, Map.of("id", "st-2", "name", "Noche",
                "cronExpression", "@daily"))))).isEmpty();
        var system = io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemEntity.class;
        var badTable = new io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemTableEntity("t-1", "pedidos --", null);
        var goodTable = new io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ExternalSystemTableEntity("t-2", "legacy_pedidos", null);
        assertThat(CatalogRules.unsafeNames(List.of(rec(system, Map.of("id", "x-1", "name", "Legacy", "tables", List.of(badTable)))))).hasSize(1);
        assertThat(CatalogRules.unsafeNames(List.of(rec(system, Map.of("id", "x-1", "name", "Legacy", "tables", List.of(goodTable)))))).isEmpty();
    }
}
