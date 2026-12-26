package io.mateu.modux.modeldrivengenerator.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.PageEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiAdapterEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiComponentNodeEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UiMenuItemEntity;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * An app hangs from its service, and need not be declared by any UI. The pages its menu opens were
 * then generated nowhere and the menu came out empty, without a word.
 */
@SpringBootTest
class UndeclaredAppPagesGenerationTest {

    private static final Path MODEL = Path.of("src", "test", "resources", "examples", "hello-mapping-store.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;

    @Test
    void its_pages_are_generated_with_the_use_case_they_fire_and_its_menu_opens_them(@TempDir Path tmp) throws Exception {
        var output = generate(tmp, null);
        assertThat(files(output, "WelcomePage.java")).hasSize(1);
        assertThat(files(output, "WelcomePage.java").getFirst()).contains("saludarUseCase.handle(");
        assertThat(files(output, "Home.java")).anyMatch(java -> java.contains("WelcomePage"));
    }

    @Test
    void an_app_that_a_ui_declares_is_generated_once_as_before(@TempDir Path tmp) throws Exception {
        var output = generate(tmp, "app");
        assertThat(files(output, "WelcomePage.java")).hasSize(1);
        assertThat(files(output, "Home.java")).anyMatch(java -> java.contains("WelcomePage"));
    }

    private Path generate(Path tmp, String declaredApp) throws Exception {
        var model = tmp.resolve("store.yaml");
        Files.copy(MODEL, model);
        repository.loadFrom(model.toAbsolutePath().toString());
        var service = repository.findAllOfType(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity.class).getFirst();
        var useCase = repository.findAllOfType(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.UseCaseEntity.class).getFirst();
        var context = repository.findAllOfType(io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.BoundedContextEntity.class).getFirst();
        repository.save(PageEntity.builder().id("welcome").name("Welcome").type("PAGE").content(List.of(
                UiComponentNodeEntity.builder().id("b").kind("button").label("Go").useCaseId(useCase.id()).build())).build());
        repository.save(UiAdapterEntity.builder().id("app").name("App").serviceId(service.id())
                .menuItems(List.of(entry())).build());
        if (declaredApp != null) {
            repository.save(UiEntity.builder().id("ui").name("Web").boundedContextId(context.id())
                    .appIds(List.of(declaredApp)).pageIds(List.of()).build());
        }
        var output = tmp.resolve("out");
        generateCode.handle(new GenerateCodeCommand("hola", output.toString(), null, false));
        return output;
    }

    private static UiMenuItemEntity entry() throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper()
                .readValue("{\"id\":\"mi\",\"label\":\"Welcome\",\"pageId\":\"welcome\"}", UiMenuItemEntity.class);
    }

    private static List<String> files(Path output, String name) throws Exception {
        try (var walk = Files.walk(output)) {
            var found = new java.util.ArrayList<String>();
            for (var p : walk.filter(p -> p.getFileName().toString().equals(name)).toList()) found.add(Files.readString(p));
            return found;
        }
    }
}
