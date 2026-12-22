package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiComponentNodeEntity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class MateuLayoutTest {

    /** Every kind the generator knows, read from its own switch: a new one is checked the day it is added. */
    @Test
    void every_kind_modux_draws_can_become_a_file_of_mateus_editor() throws Exception {
        var source = Files.readString(Path.of("src/main/java", ComponentTreeJava.class.getName().replace('.', '/') + ".java"));
        var body = source.substring(source.indexOf("private String expr("), source.indexOf("// ---- data-bound components ----"));
        var kinds = Pattern.compile("(?m)^            case ((?:\"\\w+\"(?:, )?)+) ->").matcher(body).results()
                .flatMap(m -> List.of(m.group(1).replace("\"", "").split(", ")).stream()).toList();
        assertThat(kinds).hasSizeGreaterThan(60);
        var failed = new java.util.ArrayList<String>();
        for (var kind : kinds) {
            var text = UiComponentNodeEntity.builder().id("t").kind("text").text("a \"b\" \\ c\n{x}").build();
            var node = UiComponentNodeEntity.builder().id("n").kind(kind).title("T").children(List.of(text, text)).build();
            try {
                var yaml = MateuLayout.draw(ComponentTreeJava.of(List.of(node)).expression(), "x.P");
                if (System.getenv("LAYOUTS_DUMP") != null) Files.writeString(Path.of(System.getenv("LAYOUTS_DUMP"), kind + ".yaml"), yaml);
                assertThat(yaml).startsWith("viewModel: x.P\nlayout:\n  type: ");
            } catch (MateuLayout.NotDrawable e) {
                failed.add(kind + ": " + e.getMessage());
            }
        }
        assertThat(failed).isEmpty();
    }

    @Test
    void generated_code_is_no_drawing_and_a_file_stays_under_specs_ui() {
        assertThatThrownBy(() -> MateuLayout.draw("VerticalLayout.builder().content(List.of(new RowsListing(p))).build()", "x.P"))
                .isInstanceOf(MateuLayout.NotDrawable.class).hasMessageContaining("RowsListing");
        assertThat(List.of("a.yaml", "sub/a-b.yml", "sub/a.ui.yaml")).allMatch(MateuLayout::validName);
        assertThat(List.of("../a.yaml", "/a.yaml", "a.java", "a/../b.yaml", "a.yaml\n", "a..ui.yaml", ".ui.yaml")).noneMatch(MateuLayout::validName);
    }

    @Test
    void what_binds_a_drawing_is_its_field_and_action_ids() throws Exception {
        var names = MateuLayout.names("""
                layout:
                  type: Form
                  content: [{type: FormField, id: name}, {type: Text, id: other}]
                  buttons: [{type: Button, actionId: save}]
                """);
        assertThat(names.fields()).containsExactly("name");
        assertThat(names.actions()).containsExactly("save");
    }
}
