package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class InvariantExpressionTest {

    static final Map<String, String> FIELDS = Map.of("entrada", "date", "salida", "date", "adultos", "integer",
            "importe", "decimal", "estado", "string", "motivo", "string", "vip", "bool");

    static String java(String expression) {
        return InvariantExpression.toJava(expression, FIELDS).orElse(null);
    }

    @Test
    void comparisonsBecomeJava() {
        assertThat(java("salida > entrada"))
                .isEqualTo("(this.salida == null || this.entrada == null || this.salida.compareTo(this.entrada) > 0)");
        assertThat(java("adultos >= 1 and adultos <= 4")).isEqualTo(
                "(this.adultos == null || this.adultos.compareTo(Integer.valueOf(1)) >= 0)"
                        + " && (this.adultos == null || this.adultos.compareTo(Integer.valueOf(4)) <= 0)");
        assertThat(java("importe > 0")).contains("compareTo(java.math.BigDecimal.ZERO) > 0");
        assertThat(java("estado != 'ANULADA' or motivo is not empty"))
                .isEqualTo("!java.util.Objects.equals(this.estado, \"ANULADA\") || !(this.motivo == null || this.motivo.toString().isBlank())");
        assertThat(java("not (vip and importe > 50)")).isEqualTo("!((Boolean.TRUE.equals(this.vip) && (this.importe == null || this.importe.compareTo(new java.math.BigDecimal(\"50\")) > 0)))");
        assertThat(java("motivo != null")).isEqualTo("(this.motivo != null)");
        assertThat(java("vip")).isEqualTo("Boolean.TRUE.equals(this.vip)");
        assertThat(java("entrada >= '2027-01-01'")).contains("java.time.LocalDate.parse(\"2027-01-01\")");
    }

    @Test
    void emptinessAsJavaSaysIt() {
        assertThat(java("motivo != null && !motivo.isBlank()"))
                .isEqualTo("(this.motivo != null) && !((this.motivo == null || this.motivo.isBlank()))");
        assertThat(java("motivo.isEmpty() || vip")).isEqualTo("(this.motivo == null || this.motivo.isEmpty()) || Boolean.TRUE.equals(this.vip)");
        assertThat(java("adultos.isBlank()")).isNull();                   // not a text
        assertThat(java("motivo.isBlank")).isNull();                      // not a call
        assertThat(java("motivo.trim() == ''")).isNull();                 // any other function
    }

    @Test
    void whatItCannotSayStaysForTheHook() {
        assertThat(java("the guest must be an adult")).isNull();          // prose
        assertThat(java("habitacion.capacidad >= adultos")).isNull();     // not a plain field
        assertThat(java("adultos > 'tres'")).isNull();                    // types do not match
        assertThat(java("adultos")).isNull();                             // not a condition
        assertThat(java("salida > entrada and")).isNull();                // incomplete
        assertThat(java("")).isNull();
    }

    @Test
    void todayIsTheBusinessDate() {
        assertThat(InvariantExpression.toJava("entrada >= today", FIELDS, "BusinessDate.today()").orElse(null))
                .isEqualTo("(this.entrada == null || this.entrada.compareTo(BusinessDate.today()) >= 0)");
        assertThat(InvariantExpression.toJava("businessDate < salida", FIELDS, "BusinessDate.today()").orElse(null))
                .isEqualTo("(this.salida == null || BusinessDate.today().compareTo(this.salida) < 0)");
        // without a calendar: the server's date
        assertThat(java("entrada >= today")).contains("java.time.LocalDate.now()");
        // a field named today is that field
        assertThat(InvariantExpression.toJava("entrada >= today", Map.of("entrada", "date", "today", "date"), "X").orElse(null))
                .isEqualTo("(this.entrada == null || this.today == null || this.entrada.compareTo(this.today) >= 0)");
        assertThat(java("adultos > today")).isNull();                     // types do not match
    }
}
