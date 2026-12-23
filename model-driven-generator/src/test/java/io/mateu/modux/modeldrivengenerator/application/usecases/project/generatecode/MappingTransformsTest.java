package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.CatalogRules;
import io.mateu.modux.modeldrivengenerator.domain.shared.FieldDataType;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.MappingTransform;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelFieldEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingExpressionEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingRuleEntity;
import org.junit.jupiter.api.Test;

import java.lang.reflect.RecordComponent;
import java.util.List;
import java.util.Map;

import static io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.MappingTransform.*;
import static org.assertj.core.api.Assertions.assertThat;

class MappingTransformsTest {

    /** A record with the given components set and the rest at their defaults. */
    @SuppressWarnings("unchecked")
    static <T> T rec(Class<T> type, Map<String, Object> values) {
        try {
            var components = type.getRecordComponents();
            var types = new Class<?>[components.length];
            var args = new Object[components.length];
            for (int i = 0; i < components.length; i++) {
                RecordComponent c = components[i];
                types[i] = c.getType();
                args[i] = values.containsKey(c.getName()) ? values.get(c.getName())
                        : c.getType() == boolean.class ? (Object) false : null;
            }
            return type.getDeclaredConstructor(types).newInstance(args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static ModelFieldEntity field(String id, String name, FieldDataType type) {
        return rec(ModelFieldEntity.class, Map.of("id", id, "name", name, "basicType", true, "type", type));
    }

    @Test
    void eachTransformIsNullSafeJavaOverTheSourceField() {
        var entrada = field("f1", "fechaEntrada", FieldDataType.date);
        var importe = field("f2", "importe", FieldDataType.number);
        var email = field("f3", "email", FieldDataType.string);

        assertThat(MappingTransforms.java(FORMAT_DATE, "yyyyMMdd", entrada, FieldDataType.string))
                .isEqualTo("(source.fechaEntrada() == null ? null : source.fechaEntrada().format("
                        + "java.time.format.DateTimeFormatter.ofPattern(\"yyyyMMdd\")))");
        assertThat(MappingTransforms.java(SCALE, "2", importe, FieldDataType.integer))
                .isEqualTo("(source.importe() == null ? null : new java.math.BigDecimal(String.valueOf(source.importe()))"
                        + ".movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).intValueExact())");
        assertThat(MappingTransforms.java(UPPER, null, email, FieldDataType.string))
                .isEqualTo("(source.email() == null ? null : String.valueOf(source.email()).toUpperCase(java.util.Locale.ROOT))");
        assertThat(MappingTransforms.java(DEFAULT, "sin email", email, FieldDataType.string))
                .isEqualTo("(source.email() == null || source.email().isBlank() ? \"sin email\" : source.email())");
        assertThat(MappingTransforms.java(CONSTANT, "7", null, FieldDataType.integer)).isEqualTo("7");
        assertThat(MappingTransforms.java(CONSTANT, "12.50", null, FieldDataType.money))
                .isEqualTo("new java.math.BigDecimal(\"12.50\")");
    }

    @Test
    void aLookupTranslatesCodesAndAnUnknownOneIsAnError() {
        var room = field("f1", "roomCode", FieldDataType.string);
        assertThat(MappingTransforms.java(LOOKUP, "DBL=DBLK; SGL=SNGK", room, FieldDataType.string))
                .isEqualTo("(source.roomCode() == null ? null : switch (String.valueOf(source.roomCode())) { "
                        + "case \"DBL\" -> \"DBLK\"; case \"SGL\" -> \"SNGK\"; "
                        + "default -> throw new IllegalArgumentException(\"No equivalent for code \" + source.roomCode()); })");
        assertThat(MappingTransforms.java(LOOKUP, "DBL=DBLK; *=ROH", room, FieldDataType.string))
                .contains("default -> \"ROH\";");
        assertThat(MappingTransforms.rejectingWith(MappingTransforms.java(LOOKUP, "DBL=DBLK", room, FieldDataType.string),
                "com.acme.application.BusinessRuleException.invalid"))
                .contains("default -> throw com.acme.application.BusinessRuleException.invalid(\"No equivalent for code \" + source.roomCode());");
        assertThat(MappingTransforms.problem(LOOKUP, "DBL", room, FieldDataType.string, List.of(room))).isPresent();
        assertThat(MappingTransforms.problem(LOOKUP, "DBL=DBLK", room, FieldDataType.string, List.of(room))).isEmpty();
    }

    @Test
    void aTemplateQuotesItsTextAndReadsItsFields() {
        assertThat(MappingTransforms.template("Reserva {localizador} \"confirmada\""))
                .isEqualTo("(\"Reserva \" + java.util.Objects.toString(source.localizador(), \"\") + \" \\\"confirmada\\\"\")");
        assertThat(MappingTransforms.template("{a}{b}"))
                .isEqualTo("(java.util.Objects.toString(source.a(), \"\") + java.util.Objects.toString(source.b(), \"\"))");
    }

    @Test
    void whatCannotGenerateIsSaid() {
        var entrada = field("f1", "fechaEntrada", FieldDataType.date);
        var nombre = field("f2", "nombre", FieldDataType.string);
        var fields = List.of(entrada, nombre);

        assertThat(MappingTransforms.problem(FORMAT_DATE, null, entrada, FieldDataType.string, fields)).isPresent();
        assertThat(MappingTransforms.problem(FORMAT_DATE, "yyyyMMdd", nombre, FieldDataType.string, fields))
                .hasValueSatisfying(p -> assertThat(p).contains("date or dateTime source"));
        assertThat(MappingTransforms.problem(SCALE, "dos", entrada, FieldDataType.integer, fields)).isPresent();
        assertThat(MappingTransforms.problem(TEMPLATE, "Hola {apellido}", null, FieldDataType.string, fields))
                .hasValueSatisfying(p -> assertThat(p).contains("{apellido}"));
        assertThat(MappingTransforms.problem(CONSTANT, "abc", null, FieldDataType.integer, fields)).isPresent();
        assertThat(MappingTransforms.problem(TEMPLATE, "Hola {nombre}", null, FieldDataType.string, fields)).isEmpty();
        assertThat(MappingTransforms.problem(FORMAT_DATE, "yyyyMMdd", entrada, FieldDataType.string, fields)).isEmpty();
    }

    @Test
    void theLintRejectsABrokenTransformAndFlagsEmbeddedJava() {
        var source = rec(ModelEntity.class, Map.of("id", "src", "name", "Src",
                "fields", List.of(field("f-n", "nombre", FieldDataType.string))));
        var target = rec(ModelEntity.class, Map.of("id", "tgt", "name", "Tgt",
                "fields", List.of(field("t-a", "saludo", FieldDataType.string), field("t-b", "otro", FieldDataType.string))));
        var broken = new ModelMappingRuleEntity("r1", null, "t-a",
                List.of(new ModelMappingExpressionEntity("x1", null, null, MappingTransform.TEMPLATE, "Hola {apellido}")));
        var java = new ModelMappingRuleEntity("r2", "f-n", "t-b",
                List.of(new ModelMappingExpressionEntity("x2", null, "source.nombre().trim()")));
        var mapping = rec(ModelMappingEntity.class, Map.of("id", "mm", "name", "SrcATgt",
                "sourceModelId", "src", "targetModelId", "tgt", "rules", List.of(broken, java)));

        var findings = CatalogRules.check(List.of(source, target, mapping));

        assertThat(findings).anySatisfy(f -> {
            assertThat(f.ruleId()).isEqualTo("mapping-transform");
            assertThat(f.message()).contains("r1", "{apellido}");
        });
        assertThat(findings).anySatisfy(f -> {
            assertThat(f.ruleId()).isEqualTo("mapping-embedded-code");
            assertThat(f.message()).contains("r2", "outputExpression");
        });
    }
}
