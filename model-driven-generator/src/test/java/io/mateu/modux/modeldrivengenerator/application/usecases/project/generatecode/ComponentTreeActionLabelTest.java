package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiComponentNodeEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import java.util.List;
import org.junit.jupiter.api.Test;

class ComponentTreeActionLabelTest {

    private static ComponentTreeJava.Tree action(String kind, String label, String title) {
        var approve = UseCaseEntity.builder().id("approve").name("approveOrder").title(title).build();
        var wiring = new ComponentTreeJava.Wiring(id -> null, id -> null, id -> null, id -> null,
                name -> name, id -> approve, id -> "org.example.orders", id -> null, id -> null);
        var node = UiComponentNodeEntity.builder().id("submit").kind(kind).label(label).useCaseId("approve").build();
        return ComponentTreeJava.of(List.of(node), wiring);
    }

    @Test
    void the_floating_action_keeps_the_designers_caption_in_java_and_in_the_layout() throws Exception {
        var caption = "Approve \"priority\" order";
        var tree = action("fab", caption, "Approve order");
        assertThat(tree.expression()).contains(".label(\"Approve \\\"priority\\\" order\")", "min-height:48px", "white-space:normal")
                .doesNotContain("border-radius:50%", ".label(\"+\")");
        var yaml = MateuLayout.draw(tree.expression(), "org.example.Orders");
        var layout = new ObjectMapper(new YAMLFactory()).readTree(yaml).path("layout");
        assertThat(layout.path("label").asText()).isEqualTo(caption);
        assertThat(layout.path("actionId").asText()).isEqualTo("run-approveorder");
        assertThat(tree.actionHandler()).contains("approveOrderUseCase.handle(");
    }

    @Test
    void ordinary_and_floating_buttons_name_the_action_when_the_caption_is_missing() {
        for (String kind : List.of("button", "fab")) {
            assertThat(action(kind, "  ", "Accept purchase").expression()).contains(".label(\"Accept purchase\")");
            assertThat(action(kind, null, " ").expression()).contains(".label(\"Approve Order\")");
        }
        assertThat(action("button", "Confirm", null).expression()).contains(".label(\"Confirm\")").doesNotContain(".style(");
    }

    @Test
    void an_unwired_floating_placeholder_has_a_localized_caption_without_a_fake_action() {
        var node = UiComponentNodeEntity.builder().id("empty").kind("fab").build();
        var tree = ComponentTreeJava.of(List.of(node));
        assertThat(tree.expression()).contains(".label(\"Action\")").doesNotContain(".actionId(");
        assertThat(tree.actionHandler()).isNull();
        assertThat(ComponentTreeJava.of(List.of(node), null, null, true).expression()).contains(".label(\"Acción\")");
    }
}
