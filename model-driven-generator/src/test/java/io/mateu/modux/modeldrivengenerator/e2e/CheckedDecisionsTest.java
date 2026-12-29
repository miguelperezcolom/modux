package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateadr.GenerateAdrsUseCase;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatehla.GenerateHlaUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A decision with rules: what of the model does not keep to them. */
@SpringBootTest
class CheckedDecisionsTest {

    @Autowired CommonFileRepository repository;
    @Autowired ModelLintService lint;
    @Autowired GenerateAdrsUseCase adrs;
    @Autowired GenerateHlaUseCase hla;
    @TempDir Path tmp;

    /** Billing is what uses the others, in {@code %s}. */
    private static final String MODEL = """
            projects:
            - {id: p, name: P, packageName: com.acme.p, serviceIds: [svc-a, svc-b]}
            services:
            - {id: svc-a, name: billing-api, moduleIds: [m-a]}
            - {id: svc-b, name: booking-api, moduleIds: [m-b]}
            modules:
            - {id: m-a, name: Billing, boundedContextId: billing, main: true}
            - {id: m-b, name: Booking, boundedContextId: booking, main: true}
            boundedContexts:
            - {id: billing, name: Billing, useCaseIds: [invoice, hear], projectionIds: [copy], readModelIds: [copied]}
            - {id: booking, name: Booking, aggregateIds: [stay], useCaseIds: [find], domainEventIds: [booked]}
            - {id: acl, name: Legacy door, useCaseIds: [ask]}
            aggregates:
            - {id: stay, name: Stay, modelId: stay-data}
            models:
            - {id: stay-data, name: StayData, fields: [{id: f1, name: id, basicType: true, type: string}]}
            - {id: input, name: Input, fields: [{id: f2, name: stay, basicType: true, type: string%s}]}
            readModels:
            - {id: copied, name: Stays, boundedContextId: billing, modelId: stay-data}
            domainEvents:
            - {id: booked, name: Booked, modelId: stay-data}
            queryServices:
            - {id: stays, name: StayQueries, boundedContextId: booking, operations: [{id: q1, name: byId}]}
            externalSystems:
            - {id: old, name: Old PMS, protocol: REST, direction: OUTBOUND, useCases: [{id: old-find, name: FindOld}]}
            useCases:
            - {id: invoice, name: Invoice, inputModelId: input, steps: [%s]}
            - {id: hear, name: Hear}
            - {id: find, name: FindStay}
            - {id: ask, name: AskOld, steps: [{id: s9, name: ask, type: CallExternalUseCase, externalUseCaseId: old-find}]}
            projections:
            - {id: copy, name: StayCopy, readModelId: %s}
            flows:
            - %s
            decisions:
            - {id: adr, name: Apart, rationale: Billing goes on without booking., status: %s, rules: [%s]}
            """;
    private static final String STEP = "{id: s1, name: s1, type: ", NOTHING = "";
    private static final String NO_FLOW = "{id: f, name: f, archetype: TRIGGERS, triggerAggregateId: stay, triggerEvent: Booked, targetBoundedContextId: booking, targetUseCaseId: find}";
    private static final String NO_CALLS = "{kind: NO_CALLS, fromIds: [billing], toIds: [booking]}", NO_DEPENDENCY = "{kind: NO_DEPENDENCY, fromIds: [billing], toIds: [booking]}";

    private List<String> check(String model) throws Exception {
        repository.loadFrom(Files.writeString(tmp.resolve("model.yaml"), model).toString());
        return lint.lint().stream().filter(f -> f.ruleId().startsWith("decision-")).map(f -> f.severity() + " " + f.ruleId() + " " + f.elementId() + ": " + f.message()).toList();
    }

    private static String model(String steps, String status, String rule) {
        return MODEL.formatted(NOTHING, steps, "copied", NO_FLOW, status, rule);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "CallUseCase, useCaseId: find}|FindStay", "CallQueryService, queryServiceId: stays, queryOperationId: q1}|byId", "ReadAggregate, aggregateId: stay}|Stay"})
    void everyWayOfCallingIsACall(String step, String target) throws Exception {
        assertThat(check(model(STEP + step, "ACCEPTED", NO_CALLS))).anySatisfy(f -> assertThat(f).isEqualTo(
                "ERROR decision-broken invoice: 'Billing' calls 'Booking' here (" + target + "), against the decision 'Apart': Billing goes on without booking."))
                .allMatch(f -> f.startsWith("ERROR decision-broken invoice"));
        assertThat(check(model(STEP + step, "ACCEPTED", NO_DEPENDENCY))).isNotEmpty();
        // the services they run in are the same thing
        assertThat(check(model(STEP + step, "ACCEPTED", "{kind: NO_CALLS, fromIds: [svc-a], toIds: [svc-b]}"))).isNotEmpty();
        // the other way round nobody calls
        assertThat(check(model(STEP + step, "ACCEPTED", "{kind: NO_CALLS, fromIds: [booking], toIds: [billing]}"))).isEmpty();
    }

    @Test
    void hearingAnEventCopyingDataOrReferringToItIsNotACall() throws Exception {
        var hears = MODEL.formatted(NOTHING, NOTHING, "copied", "{id: f, name: f, archetype: TRIGGERS, triggerAggregateId: stay, triggerEvent: Booked, targetBoundedContextId: billing, targetUseCaseId: hear}", "ACCEPTED", "%s");
        var copies = MODEL.formatted(NOTHING, NOTHING, "copied, sourceAggregateId: stay", NO_FLOW, "ACCEPTED", "%s");
        var refers = MODEL.formatted(", referenceAggregateId: stay", NOTHING, "copied", NO_FLOW, "ACCEPTED", "%s");
        for (var model : List.of(hears, copies, refers)) {
            assertThat(check(model.formatted(NO_CALLS))).isEmpty();
            assertThat(check(model.formatted(NO_DEPENDENCY))).singleElement().asString().startsWith("ERROR decision-broken").contains("'Billing' depends on 'Booking' here");
        }
        assertThat(check(model(NOTHING, "ACCEPTED", NO_DEPENDENCY))).isEmpty();
    }

    @Test
    void onlyOneDoor() throws Exception {
        var rule = "{kind: ONLY_FROM, fromIds: [acl], toIds: [old]}";
        assertThat(check(model(NOTHING, "ACCEPTED", rule))).isEmpty();
        assertThat(check(model(STEP + "CallExternalUseCase, externalUseCaseId: old-find}", "ACCEPTED", rule))).singleElement().asString()
                .startsWith("ERROR decision-broken invoice: 'Billing' calls 'Old PMS' here (FindOld)");
    }

    @Test
    void itDependsOnHowTheDecisionStands() throws Exception {
        var call = STEP + "CallUseCase, useCaseId: find}";
        assertThat(check(model(call, "PROPOSED", NO_CALLS))).singleElement().asString().startsWith("WARNING decision-broken invoice").contains("It would go against the proposed decision 'Apart'");
        assertThat(check(model(call, "DEPRECATED", NO_CALLS))).isEmpty();
        assertThat(check(model(call, "ACCEPTED", NO_CALLS) + "- {id: new, name: New, status: ACCEPTED, supersedesDecisionIds: [adr]}\n")).isEmpty();
        // what was there already is put up with, until it is not needed
        var except = NO_CALLS.replace("}", ", exceptIds: [invoice]}");
        assertThat(check(model(call, "ACCEPTED", except))).singleElement().asString().startsWith("WARNING decision-broken invoice").endsWith("It is one of its exceptions.");
        assertThat(check(model(NOTHING, "ACCEPTED", except))).singleElement().asString().startsWith("WARNING decision-exception adr: 'Invoice' keeps to it");
    }

    @Test
    void aRuleThatCannotBeCheckedIsNotPassedOver() throws Exception {
        assertThat(check(model(NOTHING, "ACCEPTED", "{kind: NO_CALLS, fromIds: [billing]}"))).singleElement().asString().startsWith("ERROR decision-rule adr").contains("between whom");
        assertThat(check(model(NOTHING, "ACCEPTED", "{fromIds: [billing], toIds: [booking]}"))).singleElement().asString().contains("what it asks for");
        assertThat(check(model(NOTHING, "PROPOSED", "{kind: NO_CALLS, fromIds: [billing], toIds: [find]}"))).singleElement().asString().startsWith("WARNING decision-rule adr").contains("'FindStay' is not a context");
        // about what is planned: it says nothing yet, and it is well written
        assertThat(check(model(NOTHING, "ACCEPTED", NO_CALLS.replace("booking", "next")).replace("boundedContexts:\n", "boundedContexts:\n- {id: next, name: Next, state: FUTURE}\n"))).isEmpty();
    }

    @Test
    void theDocumentsSayWhatIsChecked() throws Exception {
        check(model(NOTHING, "ACCEPTED", NO_CALLS + ", {kind: ONLY_FROM, fromIds: [acl], toIds: [old]}"));
        adrs.writeTo(tmp.resolve("adr"));
        assertThat(Files.readString(tmp.resolve("adr/apart.md"))).contains("## What is checked\n\n- Billing does not call Booking.\n- Only Legacy door calls Old PMS.\n");
        assertThat(hla.render()).contains("_Checked: Billing does not call Booking; Only Legacy door calls Old PMS._");
    }
}
