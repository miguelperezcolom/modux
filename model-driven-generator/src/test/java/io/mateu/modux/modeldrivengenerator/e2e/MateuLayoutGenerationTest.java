package io.mateu.modux.modeldrivengenerator.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.PageEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiAdapterEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiComponentNodeEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiMenuItemEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** A page drawn in Mateu's editor: modux makes the first drawing, then only binds it. */
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class MateuLayoutGenerationTest {

    private static final Path MODEL = Path.of("src", "test", "resources", "examples", "hello-mapping-store.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void the_drawing_is_made_once_and_the_page_binds_it(@TempDir Path tmp, CapturedOutput log) throws Exception {
        var model = tmp.resolve("model/store.yaml");
        Files.createDirectories(model.getParent());
        Files.copy(MODEL, model);
        repository.loadFrom(model.toAbsolutePath().toString());
        var useCase = repository.findAllOfType(UseCaseEntity.class).getFirst();
        repository.save(PageEntity.builder().id("welcome").name("Welcome").type("PAGE").layoutFile("welcome.ui.yaml").content(List.of(
                UiComponentNodeEntity.builder().id("f").kind("form").modelId(useCase.inputModelId()).build(),
                UiComponentNodeEntity.builder().id("b").kind("button").label("Go").useCaseId(useCase.id()).build())).build());
        repository.save(UiAdapterEntity.builder().id("app").name("App").serviceId(repository.findAllOfType(ServiceEntity.class).getFirst().id())
                .menuItems(List.of(new com.fasterxml.jackson.databind.ObjectMapper()
                        .readValue("{\"id\":\"mi\",\"label\":\"Welcome\",\"pageId\":\"welcome\"}", UiMenuItemEntity.class))).build());

        generate(tmp);
        var drawing = tmp.resolve("model/specs/ui/welcome.ui.yaml");
        assertThat(Files.readString(drawing)).contains("type: FormField", "id: nombre", "actionId: run-saludar");
        var page = find(tmp, "WelcomePage.java");
        assertThat(page).contains("@UISpec(\"layouts/", "implements ActionHandler {", "String nombre;", "saludarUseCase.handle(")
                .doesNotContain("ComponentTreeSupplier", "Component component(");
        assertThat(log.getOut()).doesNotContain("is not in its drawing", "which the page does not have");

        Files.writeString(drawing, Files.readString(drawing).replace("actionId: run-saludar", "actionId: run-gone").replace("label: Go", "label: Mine"));
        generate(tmp);
        assertThat(Files.readString(drawing)).contains("label: Mine");
        assertThat(find(tmp, "welcome.yaml")).contains("label: Mine");
        assertThat(log.getOut()).contains("names the action 'run-gone', which the page does not have",
                "the action 'run-saludar' of the model is not in its drawing");
    }

    private void generate(Path tmp) {
        generateCode.handle(new GenerateCodeCommand("hola", tmp.resolve("out").toString(), null, false));
    }

    private static String find(Path tmp, String name) throws Exception {
        try (var walk = Files.walk(tmp.resolve("out"))) {
            return Files.readString(walk.filter(p -> p.getFileName().toString().equals(name)).findFirst().orElseThrow());
        }
    }
}
