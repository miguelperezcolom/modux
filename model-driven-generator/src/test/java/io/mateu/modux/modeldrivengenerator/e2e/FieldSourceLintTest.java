package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintSeverity;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.AggregateEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A field nothing gives a value to is said by the lint, and it is the one the code leaves empty. */
@SpringBootTest
class FieldSourceLintTest {

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;
    @Autowired ModelLintService lint;

    @TempDir Path tmp;

    private static final String MODEL = """
            projects:
            - {id: p, name: Hotel, packageName: com.acme.hotel, outputPath: %s, serviceIds: [svc]}
            services:
            - {id: svc, name: bookings, port: 8082, moduleIds: [mod]}
            modules:
            - {id: mod, name: Bookings, boundedContextId: bc, main: true}
            boundedContexts:
            - {id: bc, name: Bookings, useCaseIds: [uc-confirm, uc-quote, uc-hook, uc-sketch, uc-bill], domainEventIds: [ev, ev-paid], readModelIds: [rm], projectionIds: [proj], subscriptionIds: [sub]}
            models:
            - id: m-command
              name: Confirmation
              fields:
              - {id: a1, name: locator, basicType: true, type: string}
              - {id: a2, name: totalAmount, basicType: true, type: number}
            - id: m-event
              name: Confirmed
              fields:
              - {id: b1, name: locator, basicType: true, type: string}
              - {id: b2, name: total, basicType: true, type: number}
              - {id: b3, name: guest, basicType: true, type: string}
            - id: m-paid
              name: Paid
              fields:
              - {id: c1, name: locator, basicType: true, type: string}
              - {id: c2, name: paidOn, basicType: true, type: date}
            - id: m-answer
              name: Quote
              fields:
              - {id: d1, name: locator, basicType: true, type: string}
              - {id: d2, name: price, basicType: true, type: number}
            - id: m-row
              name: BookingRow
              fields:
              - {id: e0, name: id, basicType: true, type: string}
              - {id: e1, name: guest, basicType: true, type: string}
              - {id: e2, name: paidOn, basicType: true, type: date}
              - {id: e3, name: room, basicType: true, type: string}
            - id: m-bill
              name: Bill
              fields:
              - {id: g1, name: locator, basicType: true, type: string}
              - {id: g2, name: taxId, basicType: true, type: string, validations: [{id: v1, type: NotBlank}]}
              - {id: g3, name: notes, basicType: true, type: string}
            domainEvents:
            - {id: ev, name: BookingConfirmed, modelId: m-event}
            - {id: ev-paid, name: BookingPaid, modelId: m-paid}
            readModels:
            - {id: rm, name: BookingList, modelId: m-row, boundedContextId: bc}
            projections:
            - id: proj
              name: BookingListProjection
              readModelId: rm
              handlers:
              - {id: h1, name: confirmed, type: Create, domainEventId: ev}
              - {id: h2, name: paid, type: Update, domainEventId: ev-paid}
            subscriptions:
            - id: sub
              name: OnPaid
              eventName: BookingPaid
              topicName: bookingpaid
              inputModelId: m-paid
              actions:
              - {id: act, name: bill, type: CallUseCase, useCaseId: uc-bill}
            useCases:
            - id: uc-confirm
              name: ConfirmBooking
              inputModelId: m-command
              steps:
              - {id: s1, name: publish, type: PublishDomainEvent, domainEventId: ev}
            - id: uc-quote
              name: QuoteBooking
              inputModelId: m-command
              outputModelId: m-answer
              steps:
              - {id: s2, name: publish, type: PublishDomainEvent, domainEventId: ev-paid}
            - id: uc-hook
              name: ConfirmByHand
              inputModelId: m-command
              outputModelId: m-answer
              steps:
              - {id: s3, name: decide, type: Custom, intent: Works the rest out}
              - {id: s4, name: publish, type: PublishDomainEvent, domainEventId: ev}
            - {id: uc-sketch, name: SketchBooking, inputModelId: m-command, outputModelId: m-answer}
            - {id: uc-bill, name: BillBooking, inputModelId: m-bill}
            """;

    @BeforeEach
    void load() throws Exception {
        var model = tmp.resolve("model-driven-store.yaml");
        Files.writeString(model, MODEL.formatted(tmp.resolve("out")));
        repository.loadFrom(model.toString());
    }

    private List<LintFinding> of(String elementId) {
        return lint.lint().stream().filter(f -> "field-without-source".equals(f.ruleId()) && elementId.equals(f.elementId())).toList();
    }

    @Test
    void anEventFieldNothingGivesIsWhatTheCodeLeavesEmpty() throws Exception {
        assertThat(of("uc-confirm")).singleElement().satisfies(f -> {
            assertThat(f.severity()).isEqualTo(LintSeverity.WARNING);
            assertThat(f.message()).contains("total, guest of the event BookingConfirmed").doesNotContain("locator");
            // what was probably meant
            assertThat(f.message()).contains("Is total the 'totalAmount' it already has?");
        });

        var out = tmp.resolve("out");
        generateCode.handle(new GenerateCodeCommand("p", out.toString(), null, false));
        try (var files = Files.walk(out)) {
            var code = Files.readString(files.filter(f -> f.endsWith("ConfirmBookingUseCase.java")).findFirst().orElseThrow());
            assertThat(code).contains("null /* TODO: total */").contains("null /* TODO: guest */");
        }
    }

    @Test
    void anAnswerThatCannotBeBuilt() {
        assertThat(of("uc-quote")).anySatisfy(f -> assertThat(f.message()).contains("price of its answer").contains("(null)"));
    }

    @Test
    void aCustomStepOrAUseCaseStillWithoutStepsIsNotAGap() {
        assertThat(of("uc-hook")).isEmpty();
        assertThat(of("uc-sketch")).isEmpty();
    }

    @Test
    void aReadModelMissesOnlyWhatNoneOfItsEventsBrings() {
        assertThat(of("proj")).singleElement()
                .satisfies(f -> assertThat(f.message()).contains("Nothing gives a value to room of the read model"));
    }

    @Test
    void ofWhatAMessageDoesNotBringOnlyTheRequiredIsAWarning() {
        assertThat(of("sub")).extracting(LintFinding::severity).containsExactly(LintSeverity.WARNING, LintSeverity.INFO);
        assertThat(of("sub").get(0).message()).contains("taxId of the use case BillBooking").doesNotContain("notes");
    }

    @Test
    void eachOneSaysWhatModelCouldBringIt() {
        assertThat(of("uc-confirm").get(0).fixes()).containsExactly(
                new LintFinding.Fix("total", "number", "m-command", "Confirmation"),
                new LintFinding.Fix("guest", "string", "m-command", "Confirmation"));
        // any of the events it hears
        assertThat(of("proj").get(0).fixes()).extracting(LintFinding.Fix::modelId).containsExactlyInAnyOrder("m-event", "m-paid");
        assertThat(of("sub").get(0).fixes()).containsExactly(new LintFinding.Fix("taxId", "string", "m-paid", "Paid"));
    }

    /** The command of a CRUD use case is made of the aggregate's fields, whatever its input model says. */
    @Test
    void whatACreationMissesIsAddedToTheAggregate() throws Exception {
        // a copy: loading a model writes its schema next to it
        var model = Files.copy(Path.of("../sample/patterns/saga/model-driven-store.yaml"), tmp.resolve("saga.yaml"));
        repository.loadFrom(model.toString());
        var gap = lint.lint().stream().filter(f -> "field-without-source".equals(f.ruleId()) && "uc-crearPedido".equals(f.elementId())).findFirst().orElseThrow();
        var aggregate = repository.findById("pedido", AggregateEntity.class).orElseThrow();
        assertThat(gap.fixes()).extracting(LintFinding.Fix::field).containsExactly("pedidoRef", "sku", "unidades");
        assertThat(gap.fixes()).extracting(LintFinding.Fix::modelId).containsOnly(aggregate.modelId());
    }

    @Test
    void theModelIsLeftAsItWas() {
        var before = List.copyOf(repository.allElements());
        lint.lint();
        assertThat(repository.allElements()).containsExactlyInAnyOrderElementsOf(before);
    }
}
