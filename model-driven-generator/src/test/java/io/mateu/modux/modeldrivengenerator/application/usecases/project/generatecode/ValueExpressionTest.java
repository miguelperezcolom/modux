package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ValueExpressionTest {

    static final String STATUS = InvariantExpression.enumType("Status", List.of("OPEN", "CLOSED"));
    static final Map<String, String> OPERANDS = Map.of("units", "integer|c.units()", "price", "decimal|c.price()", "name", "string|c.name()",
            "due", "date|c.due()", "vip", "bool|c.vip()", "status", STATUS + "|c.status()", "input.status", "string|input.status()", "client", "ref|c.clientId()");

    static String java(String expression, String type) {
        return ValueExpression.toJava(expression, type, OPERANDS, "today()").orElse(null);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '~', quoteCharacter = '`', value = {
            "5 ~ integer ~ 5",
            "-5 ~ integer ~ -5",
            "5 ~ decimal ~ new java.math.BigDecimal(\"5\")",
            "units ~ integer ~ c.units()",
            "units - 1 ~ integer ~ c.units() == null ? null : c.units() - 1",
            "2 * (units + 1) ~ integer ~ c.units() == null ? null : 2 * (c.units() + 1)",
            "units ~ decimal ~ c.units() == null ? null : java.math.BigDecimal.valueOf(c.units())",
            "price * 2 ~ decimal ~ c.price() == null ? null : c.price().multiply(new java.math.BigDecimal(\"2\"))",
            "'a \"b\"' ~ string ~ \"a \\\"b\\\"\"",
            "'n-' + name ~ string ~ c.name() == null ? null : \"n-\" + c.name()",
            "today ~ date ~ today()",
            "due - 3 ~ date ~ c.due() == null ? null : c.due().minusDays(3)",
            "'2026-01-31' ~ date ~ java.time.LocalDate.parse(\"2026-01-31\")",
            "true ~ bool ~ true",
            "units > 3 ~ bool ~ (c.units() != null && c.units().compareTo(Integer.valueOf(3)) > 0)",
            "client ~ ref ~ c.clientId()"})
    void what_it_understands(String expression, String type, String expected) {
        assertThat(java(expression, type)).isEqualTo(expected);
    }

    @Test
    void one_of_an_enumeration_is_a_value_of_it_or_a_text_received() {
        assertThat(java("CLOSED", STATUS)).isEqualTo("Status.CLOSED");
        assertThat(java("'CLOSED'", STATUS)).isEqualTo("Status.CLOSED");
        assertThat(java("status", STATUS)).isEqualTo("c.status()");
        assertThat(java("input.status", STATUS)).isEqualTo("input.status() == null ? null : Status.valueOf(input.status())");
        assertThat(java("LOST", STATUS)).isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "units / 2 | integer", "price | integer", "1.5 | integer", "nobody | string", "name * 2 | string", "units +| integer",
            "'2026-13' | date", "round(price) | decimal", "name | ref", "(units | integer"})
    void what_it_does_not_is_left_to_the_developer(String expression, String type) {
        assertThat(java(expression, type)).isNull();
    }

    @Test
    void a_yes_or_no_that_nobody_said_is_copied_and_not_taken_for_a_no() {
        var operands = java.util.Map.of("input.broken", "bool|input.broken()", "input.urgent", "bool|input.urgent()");
        assertThat(ValueExpression.toJava("input.broken", "bool", operands, "today()").orElseThrow()).isEqualTo("input.broken()");
        assertThat(ValueExpression.toJava("input.broken or input.urgent", "bool", operands, "today()").orElseThrow()).isEqualTo("Boolean.TRUE.equals(input.broken()) || Boolean.TRUE.equals(input.urgent())");
    }
}
