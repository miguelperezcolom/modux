package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.AggregateSamples.Condition;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.AggregateSamples.Field;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AggregateSamplesTest {

    @Test
    void nullIsARefusalForRequiredFieldsAndNeverAValidFallback() {
        var required = new FieldConstraints.Rule("value != null", "required", java.util.Objects::nonNull, null);
        var field = new Field("value", "integer", List.of(required), null);
        var samples = AggregateSamples.of(List.of(field), List.of()).orElseThrow();
        assertThat(samples.values()).containsExactly("1");
        assertThat(samples.refusals().getFirst().values()).containsExactly("null");
        assertThat(AggregateSamples.of(List.of(field), List.of(new Condition("value == null", "missing")))).isEmpty();
        assertThat(AggregateSamples.of(List.of(new Field("value", null, List.of(required), null)), List.of())).isEmpty();
    }

    private static Field field(String name, String type) {
        return new Field(name, type, List.of(), null);
    }

    private static final Field STATUS = field("status", "enum:Status:OPEN,CLOSED");

    @Test
    void oneSetKeepsEveryRuleAndEachRuleHasOneThatBreaksOnlyIt() {
        var samples = AggregateSamples.of(List.of(field("adults", "integer"), field("total", "decimal"), field("entry", "date"), field("exit", "date"), STATUS, field("reason", "string")),
                List.of(new Condition("adults >= 2 and adults <= 4", "Two to four"), new Condition("exit > entry", "It ends after it starts"),
                        new Condition("total > 50.5", "Too little"), new Condition("status != CLOSED or reason is not empty", "Say why"))).orElseThrow();
        assertThat(samples.values()).containsExactly("2", "new java.math.BigDecimal(\"51.5\")", "java.time.LocalDate.parse(\"2027-01-15\")",
                "java.time.LocalDate.parse(\"2999-01-15\")", "Status.OPEN", "\"sample\"");
        assertThat(samples.commandValues()).contains("\"OPEN\"");
        assertThat(samples.refusals()).extracting(AggregateSamples.Refusal::message).containsExactly("Two to four", "It ends after it starts", "Too little", "Say why");
        assertThat(samples.refusals().get(0).values()).startsWith("1").endsWith("Status.OPEN", "\"sample\"");
        assertThat(samples.refusals().get(3).values()).endsWith("Status.CLOSED", "null");
    }

    @Test
    void whatCannotBeEvaluatedHasNoSample() {
        for (var rule : List.of("entry >= today", "status == MISSING", "size(total) > 3", "unknown is not empty"))
            assertThat(AggregateSamples.of(List.of(field("entry", "date"), field("total", "decimal"), STATUS), List.of(new Condition(rule, "no")))).as(rule).isEmpty();
        // nothing keeps both
        assertThat(AggregateSamples.of(List.of(STATUS), List.of(new Condition("status == OPEN", "a"), new Condition("status == CLOSED", "b")))).isEmpty();
    }

    @Test
    void aRuleThatAlwaysHoldsIsNotTestedForARefusal() {
        var samples = AggregateSamples.of(List.of(STATUS), List.of(new Condition("status == OPEN or status != OPEN", "never"))).orElseThrow();
        assertThat(samples.refusals()).isEmpty();
    }

    @Test
    void aFieldTheAggregateSetsByItselfStaysAsItIsBorn() {
        var born = new Field("status", STATUS.type(), List.of(), new AggregateSamples.Constant("Status", "OPEN"));
        var samples = AggregateSamples.of(List.of(born, field("reason", "string")), List.of(new Condition("status == OPEN or reason is not empty", "x"))).orElseThrow();
        assertThat(samples.values()).startsWith("Status.OPEN");
        assertThat(samples.refusals()).isEmpty();
    }

    @Test
    void testsOfRulesThatSayTheSameHaveDifferentNames() {
        var samples = AggregateSamples.of(List.of(field("a", "integer"), field("b", "integer")),
                List.of(new Condition("a > 0", "¡Añádelo!"), new Condition("b > 0", "¡Añádelo!"))).orElseThrow();
        assertThat(samples.refusals()).extracting(AggregateSamples.Refusal::method).containsExactly("refuses_anadelo", "refuses_anadelo_2");
    }
}
