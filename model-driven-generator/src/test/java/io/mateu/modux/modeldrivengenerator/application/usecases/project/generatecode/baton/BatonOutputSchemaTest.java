package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.baton;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BatonOutputSchemaTest {
    private ModelEntity model(String fields) throws Exception {
        return new ObjectMapper().readValue("{\"id\":\"root\",\"fields\":[" + fields + "]}", ModelEntity.class);
    }

    @Test
    void batonDialectAcceptsOnlyClosedTypedBoundedResponses() throws Exception {
        var root = model("""
                {"name":"decision","type":"string","validations":[{"type":"Size","params":"max=4"}]},
                {"name":"items","type":"array","modelId":"item","validations":[{"type":"Size","params":"1"}]}
                """);
        var item = new ObjectMapper().readValue("""
                {"id":"item","fields":[{"name":"confirmed","type":"bool"},{"name":"amount","type":"integer"}]}
                """, ModelEntity.class);
        var mapper = new tools.jackson.databind.ObjectMapper();
        var registry = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12);
        var schema = registry.getSchema(mapper.readTree(mapper.writeValueAsBytes(BatonOutputSchema.of(root, id -> item))));
        String valid = """
                {"decision":"yes","items":[{"confirmed":true,"amount":42}]}
                """;
        assertThat(schema.validate(mapper.readTree(valid))).isEmpty();
        for (String invalid : java.util.List.of("{}", "[]", valid.replace("yes", "oversize"),
                valid.replace("true", "\"true\""), valid.replace("42", "2147483648"),
                valid.replace("42", "42,\"extra\":1"), valid.replace("42", "null"),
                valid.replace("[{", "[{\"confirmed\":true,\"amount\":2},{"))) {
            assertThat(schema.validate(mapper.readTree(invalid))).as(invalid).isNotEmpty();
        }
    }

    @Test
    void refusesLossyUnknownRecursiveOrOversizedDefinitions() throws Exception {
        for (String fields : java.util.List.of("", "{\"name\":\"not a field\"}", "{\"name\":\"v\"},{\"name\":\"v\"}",
                "{\"name\":\"v\",\"modelId\":\"missing\"}", "{\"name\":\"v\",\"modelId\":\"root\"}",
                "{\"name\":\"v\",\"type\":\"file\"}")) {
            var model = model(fields);
            assertThatThrownBy(() -> BatonOutputSchema.of(model, id -> id.equals("root") ? model : null))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("output schema");
        }
        var wide = model(java.util.stream.IntStream.range(0, 33)
                .mapToObj(i -> "{\"name\":\"f" + i + "\",\"collection\":true,\"type\":\"bool\"}")
                .collect(java.util.stream.Collectors.joining(",")));
        assertThatThrownBy(() -> BatonOutputSchema.of(wide, id -> null)).hasMessageContaining("1024");
    }
}
