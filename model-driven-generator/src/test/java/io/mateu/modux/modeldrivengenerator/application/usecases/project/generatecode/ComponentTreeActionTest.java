package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ModelMappingEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiComponentNodeEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A button of a designed page: what its use case answers is shown, and its mapping transforms. */
class ComponentTreeActionTest {

    private static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private static <T> T read(Class<T> type, String json) throws Exception {
        return JSON.readValue(json.replace('\'', '"'), type);
    }

    private static String handler(String rule, String outputModelId) throws Exception {
        var models = Map.of(
                "form", read(ModelEntity.class, "{'id':'form','name':'Form','fields':[{'id':'who','name':'who','basicType':true,'type':'string'}]}"),
                "in", read(ModelEntity.class, "{'id':'in','name':'In','fields':[{'id':'name','name':'name','basicType':true,'type':'string'}]}"),
                "out", read(ModelEntity.class, "{'id':'out','name':'Out','fields':[{'id':'msg','name':'message','basicType':true,'type':'string'}]}"));
        var greet = read(UseCaseEntity.class, "{'id':'greet','name':'Greet','inputModelId':'in'"
                + (outputModelId == null ? "" : ",'outputModelId':'" + outputModelId + "'") + "}");
        var mapping = read(ModelMappingEntity.class,
                "{'id':'mm','name':'FormToIn','sourceModelId':'form','targetModelId':'in','rules':[" + rule + "]}");
        var wiring = new ComponentTreeJava.Wiring(models::get, id -> null, id -> "x", id -> null, n -> n,
                id -> greet, id -> "com.acme.hi", id -> null, id -> mapping);
        return ComponentTreeJava.of(List.of(
                UiComponentNodeEntity.builder().id("f").kind("form").modelId("form").build(),
                UiComponentNodeEntity.builder().id("b").kind("button").label("Go").useCaseId("greet").mappingId("mm").build()),
                wiring).actionHandler();
    }

    @Test
    void the_toast_says_what_the_use_case_answered() throws Exception {
        var java = handler("{'id':'r','sourceFieldId':'who','targetFieldId':'name'}", "out");
        assertTrue(java.contains("var result = greetUseCase.handle(new GreetCommand(who));"), java);
        assertTrue(java.contains("result == null ? \"Greet done\" : \"Message: \" + result.message()"), java);
    }

    @Test
    void a_use_case_that_answers_nothing_only_says_it_is_done() throws Exception {
        var java = handler("{'id':'r','sourceFieldId':'who','targetFieldId':'name'}", null);
        assertFalse(java.contains("result"), java);
        assertTrue(java.contains("Message.success(\"Greet done\")"), java);
    }

    @Test
    void a_transformation_of_the_mapping_reads_the_fields_of_the_page() throws Exception {
        var java = handler("{'id':'r','sourceFieldId':'who','targetFieldId':'name','expressions':[{'id':'x','transform':'UPPER'}]}", "out");
        assertTrue(java.contains("who == null ? null : String.valueOf(who).toUpperCase(java.util.Locale.ROOT)"), java);
        assertFalse(java.contains("source."), java);
    }

    @Test
    void a_transformation_that_reads_a_field_the_page_does_not_have_sends_null() throws Exception {
        var java = handler("{'id':'r','sourceFieldId':'gone','targetFieldId':'name','expressions':[{'id':'x','transform':'TEMPLATE','argument':'{other}'}]}", "out");
        assertTrue(java.contains("new GreetCommand(null)"), java);
    }
}
