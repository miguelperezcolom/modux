package io.mateu.modux.plugin;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintSeverity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the code of a custom step does, against what the model says: neither hides anything from the other. */
class CustomCodeTest {

    @TempDir Path dir;

    private static final String MODEL = """
            projects:
              - {id: p, name: Demo, packageName: com.example}
            useCases:
              - id: uc
                name: Find late loans
                steps:
                  - {id: s, name: find, type: Custom%s}
                  - {id: s2, name: tell, type: PublishDomainEvent, domainEventId: told}
            aggregates:
              - {id: loan, name: Loan}
              - {id: member, name: Member}
            domainEvents:
              - {id: late, name: LoanLate}
              - {id: told, name: MemberTold}
            readModels:
              - {id: today, name: Today}
            """;

    private static final String CODE = """
            public class DefaultFindLateLoansSteps implements FindLateLoansSteps {
                private final LoanRepository loans;
                private final LoanLatePublisher events;
                private final MemberToldPublisher told;
                private final TodayReadModelQueryService today;
                private final Helper helper;
                // members.save(member) was here
                public void find(Command c) {
                    log("loans.delete(x) MemberRepository members;");
                    loans.findAll().forEach(l -> { loans
                            .save(l); events.publish(new LoanLate(l)); told.publish(new MemberTold(l)); });
                }
            }
            """;

    private List<LintFinding> check(String declared, String code) throws Exception {
        var model = Files.writeString(dir.resolve("model.yaml"), MODEL.formatted(declared));
        var custom = Files.createDirectories(dir.resolve("out/svc/svc-custom/src/main/java/com/example/custom"));
        Files.writeString(custom.resolve("DefaultFindLateLoansSteps.java"), code);
        Files.writeString(custom.resolve("Helper.java"), "class Helper { MemberRepository all; void x() { all.findAll(); } }");
        return CustomCode.check(ModuxModel.read(model), dir.resolve("out"));
    }

    @Test
    void what_the_code_does_and_the_model_does_not_say() throws Exception {
        var found = check("", CODE);

        assertEquals(1, found.size());
        assertEquals(LintSeverity.WARNING, found.getFirst().severity());
        assertTrue(found.getFirst().message().contains("publishes LoanLate; changes Loan; reads Today, Member,"), found.getFirst().message());
        assertEquals(List.of("s/publishesEventIds/late", "s/changesAggregateIds/loan", "s/readsIds/today", "s/readsIds/member"),
                found.getFirst().declares().stream().map(d -> d.stepId() + "/" + d.field() + "/" + d.id()).toList());
    }

    @Test
    void only_looking_is_advice_and_all_said_is_nothing() throws Exception {
        assertEquals(List.of(LintSeverity.INFO), check(", publishesEventIds: [late], changesAggregateIds: [loan]", CODE).stream().map(LintFinding::severity).toList());
        assertEquals(List.of(), check(", publishesEventIds: [late], changesAggregateIds: [loan], readsIds: [member, today]", CODE));
    }

    @Test
    void what_the_model_says_and_the_code_does_not_do_unless_it_is_still_to_be_written() throws Exception {
        var says = ", publishesEventIds: [late], changesAggregateIds: [loan]";
        var empty = "class DefaultFindLateLoansSteps implements FindLateLoansSteps { final LoanRepository loans; public void find() { %s } }";
        var found = check(says + ", readsIds: [member]", empty.formatted("loans.findAll();"));

        assertTrue(found.stream().anyMatch(f -> f.message().contains("The model says it publishes LoanLate; changes Loan,")), found.toString());
        assertEquals(List.of(), check(says, empty.formatted("throw new UnsupportedOperationException();")));
    }

    @Test
    void nothing_generated_nothing_to_compare() throws Exception {
        assertEquals(List.of(), CustomCode.check(ModuxModel.read(Files.writeString(dir.resolve("m.yaml"), MODEL.formatted(""))), dir.resolve("nowhere")));
    }
}
