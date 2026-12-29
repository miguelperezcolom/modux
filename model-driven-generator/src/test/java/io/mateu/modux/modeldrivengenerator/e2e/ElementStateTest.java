package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintFinding;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.LintSeverity;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatehla.GenerateHlaUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

/** {@code state} (docs/design/element-state.md): nothing is made from what is planned; what is on its way out is made and marked. */
@SpringBootTest
class ElementStateTest {

    private static final Path MODEL = Path.of("../sample/patterns/pedidos/model-driven-store.yaml");

    @Autowired CommonFileRepository repository;
    @Autowired GenerateCodeUseCase generateCode;
    @Autowired ModelLintService lint;
    @Autowired GenerateHlaUseCase hla;

    @Test
    void aSystemIsGeneratedAsIfWhatIsPlannedWereNotThere(@TempDir Path tmp) throws Exception {
        open();
        var before = generated(tmp.resolve("before"));
        var errors = errors();

        plan(ElementState.FUTURE, tmp.resolve("model"));
        var after = generated(tmp.resolve("after"));

        assertThat(after.keySet()).isEqualTo(before.keySet());
        before.forEach((file, content) -> assertThat(after.get(file)).as(file).isEqualTo(content));
        assertThat(hla.render()).contains("**CancelLater** (use case)", "**Loyalty** (bounded context)").containsOnlyOnce("CancelLater");
        // it is only taken out while generating
        assertThat(repository.findById("cancel-later", UseCaseEntity.class)).isPresent();
        assertThat(errors()).isEqualTo(errors);
    }

    @Test
    void withoutTheStateTheSameElementsAreGenerated(@TempDir Path tmp) throws Exception {
        plan(null, tmp.resolve("model"));
        assertThat(generated(tmp.resolve("out")).keySet()).anyMatch(f -> f.contains("CancelLater")).anyMatch(f -> f.contains("CancelLaterCommand"));
    }

    @Test
    void whatIsOfTodayCannotNeedWhatIsPlanned(@TempDir Path tmp) throws Exception {
        open();
        var aggregate = repository.findAllOfType(AggregateEntity.class).getFirst();
        edit(tmp.resolve("model"), aggregate.toBuilder().state(ElementState.FUTURE).build());

        var needs = lint.lint().stream().filter(f -> f.ruleId().equals("needs-future")).toList();
        assertThat(needs).isNotEmpty().allMatch(f -> f.severity() == LintSeverity.ERROR && f.message().contains("'" + aggregate.name() + "'"));
        assertThat(lint.lint()).noneMatch(f -> f.ruleId().equals("referential-integrity"));
    }

    @Test
    void whatIsMissingInWhatIsPlannedStopsNobody(@TempDir Path tmp) throws Exception {
        plan(ElementState.FUTURE, tmp.resolve("model"));
        var later = repository.findById("cancel-later", UseCaseEntity.class).orElseThrow();
        edit(tmp.resolve("model2"), later.toBuilder().inputModelId("not-thought-yet").build());

        assertThat(lint.lint()).filteredOn(f -> "cancel-later".equals(f.elementId()) && f.ruleId().equals("referential-integrity"))
                .isNotEmpty().allMatch(f -> f.severity() == LintSeverity.WARNING);
    }

    @Test
    void whoSavesAnElementWithoutKnowingItsStateDoesNotLoseIt(@TempDir Path tmp) throws Exception {
        plan(ElementState.FUTURE, tmp.resolve("model"));
        var later = repository.findById("cancel-later", UseCaseEntity.class).orElseThrow();
        repository.save(later.toBuilder().state(null).name("CancelMuchLater").build());
        assertThat(Files.readString(tmp.resolve("model/useCases/cancel-later.yaml"))).contains("CancelMuchLater").contains("FUTURE");
    }

    @Test
    void whatIsOnItsWayOutIsGeneratedAndMarked(@TempDir Path tmp) throws Exception {
        open();
        var useCase = repository.findAllOfType(UseCaseEntity.class).stream().filter(u -> u.name().equals("PrepararLinea")).findFirst().orElseThrow();
        edit(tmp.resolve("published"), useCase.toBuilder().exposedAsRest(true).build());
        var before = generated(tmp.resolve("before"));
        var context = repository.findAllOfType(BoundedContextEntity.class).stream().filter(c -> c.useCaseIds() != null && !c.useCaseIds().isEmpty()).findFirst().orElseThrow();
        edit(tmp.resolve("model"), context.toBuilder().state(ElementState.DEPRECATED).build());
        var after = generated(tmp.resolve("after"));

        assertThat(after.keySet()).isEqualTo(before.keySet());
        // the mark is all that changes in the code
        before.forEach((file, content) -> {
            if (file.endsWith(".java")) assertThat(after.get(file).replaceAll("@Deprecated\\s+", "")).as(file).isEqualTo(content);
        });
        var marked = after.entrySet().stream().filter(e -> e.getValue().contains("@Deprecated")).map(e -> e.getKey().substring(e.getKey().lastIndexOf('/') + 1)).toList();
        assertThat(marked).contains("PrepararLineaUseCase.java", "PrepararLineaController.java", "Preparacion.java");
        assertThat(after.entrySet().stream().filter(e -> e.getKey().endsWith(".openapi.yaml")).map(Map.Entry::getValue).toList())
                .isNotEmpty().allMatch(y -> y.contains("deprecated: true"));
        assertThat(hla.render()).contains("**PrepararLinea** (use case)");
        assertThat(errors()).isEmpty();
    }

    @Test
    void whatStaysAndUsesItIsTold(@TempDir Path tmp) throws Exception {
        open();
        var aggregate = repository.findAllOfType(AggregateEntity.class).getFirst();
        edit(tmp.resolve("model"), aggregate.toBuilder().state(ElementState.DEPRECATED).build());
        assertThat(lint.lint()).filteredOn(f -> f.ruleId().equals("uses-deprecated"))
                .isNotEmpty().allMatch(f -> f.severity() == LintSeverity.WARNING && f.message().contains("'" + aggregate.name() + "'"))
                .noneMatch(f -> f.elementType().equals("BoundedContextEntity") || f.elementType().equals("ModuleEntity"));
    }

    @Test
    void theDayItIsWithdrawnIsToldToWhoUsesIt(@TempDir Path tmp) throws Exception {
        open();
        var useCase = repository.findAllOfType(UseCaseEntity.class).stream().filter(u -> u.name().equals("PrepararLinea")).findFirst().orElseThrow();
        var context = repository.findAllOfType(BoundedContextEntity.class).stream().filter(c -> c.useCaseIds() != null && c.useCaseIds().contains(useCase.id())).findFirst().orElseThrow();
        var event = new DomainEventEntity("linea-preparada", "LineaPreparada", useCase.inputModelId(), true, null, "pedidos.linea-preparada", null, null, null, null,
                false, null, null, null, null, false, useCase.projectId(), null, null, "2099-01-31");
        edit(tmp.resolve("model"), useCase.toBuilder().exposedAsRest(true).sunsetDate("2099-06-30").build(), event,
                context.toBuilder().domainEventIds(List.of(event.id())).build());
        assertThat(errors()).isEmpty();
        assertThat(lint.lint()).extracting(LintFinding::ruleId).doesNotContain("contract-overdue");
        var files = generated(tmp.resolve("out"));
        assertThat(one(files, "/PrepararLineaController.java")).contains("@Deprecated", "response.setHeader(\"Sunset\", \"Tue, 30 Jun 2099 00:00:00 GMT\")");
        assertThat(files.entrySet().stream().filter(e -> e.getKey().endsWith(".openapi.yaml")).map(Map.Entry::getValue)).anyMatch(y -> y.contains("deprecated: true") && y.contains("30 Jun 2099"));
        assertThat(files.entrySet().stream().filter(e -> e.getKey().endsWith(".asyncapi.yaml")).map(Map.Entry::getValue)).anyMatch(y -> y.contains("published until 2099-01-31"));
        assertThat(files.get("docs/catalog.md")).contains("| v1, until 2099-06-30 |", event.name() + " (until 2099-01-31)");
        var contracts = new com.fasterxml.jackson.databind.ObjectMapper().readTree(files.get("docs/catalog.json")).path("contracts");
        assertThat(contracts).filteredOn(c -> c.has("sunset")).extracting(c -> c.path("state").asText() + " " + c.path("sunset").asText())
                .containsExactlyInAnyOrder("DEPRECATED 2099-06-30", "DEPRECATED 2099-01-31");

        // a day that has come, and one that is not a day
        repository.save(repository.findById(useCase.id(), UseCaseEntity.class).orElseThrow().toBuilder().sunsetDate("2020-01-01").build());
        assertThat(lint.lint()).filteredOn(f -> f.ruleId().equals("contract-overdue")).singleElement()
                .satisfies(f -> assertThat(f.message()).contains("2020-01-01").contains("still there"));
        repository.save(repository.findById(useCase.id(), UseCaseEntity.class).orElseThrow().toBuilder().sunsetDate("next summer").build());
        assertThat(errors()).singleElement().asString().contains("next summer");
        // who saves it without knowing the day does not lose it
        repository.save(repository.findById(useCase.id(), UseCaseEntity.class).orElseThrow().toBuilder().sunsetDate(null).build());
        assertThat(repository.findById(useCase.id(), UseCaseEntity.class).orElseThrow().sunsetDate()).isEqualTo("next summer");
    }

    private static String one(Map<String, String> files, String end) {
        return files.entrySet().stream().filter(e -> e.getKey().endsWith(end)).map(Map.Entry::getValue).findFirst().orElseThrow();
    }

    /** A copy: opening a model writes its schema next to it. */
    private void open() throws Exception {
        repository.loadFrom(Files.copy(MODEL, Files.createTempDirectory("future").resolve("model-driven-store.yaml")).toString());
    }

    /** Planned: a use case with its data and what starts it, and a whole context with its service. */
    private void plan(ElementState state, Path to) throws Exception {
        open();
        var useCase = repository.findAllOfType(UseCaseEntity.class).stream().filter(u -> u.inputModelId() != null).findFirst().orElseThrow();
        var context = repository.findAllOfType(BoundedContextEntity.class).stream().filter(c -> c.useCaseIds() != null && c.useCaseIds().contains(useCase.id())).findFirst().orElseThrow();
        var input = repository.findById(useCase.inputModelId(), ModelEntity.class).orElseThrow();
        edit(to,
                new ModelEntity("cancel-later-input", "CancelLaterInput", input.fields(), input.validations(), input.projectId(), input.mixinModelIds()),
                useCase.toBuilder().id("cancel-later").name("CancelLater").restPath(null).inputModelId("cancel-later-input").state(state).build(),
                context.toBuilder().useCaseIds(plus(context.useCaseIds(), "cancel-later")).build(),
                BoundedContextEntity.builder().id("loyalty").name("Loyalty").aggregateIds(List.of()).useCaseIds(List.of("earn-points")).state(state).build(),
                UseCaseEntity.builder().id("earn-points").name("EarnPoints").steps(List.of()).build());
    }

    private static List<String> plus(List<String> ids, String id) {
        var out = new ArrayList<>(ids);
        out.add(id);
        return out;
    }

    /** The loaded model with these elements, written as files and opened again. */
    private void edit(Path to, io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable... elements) throws Exception {
        for (var e : elements) repository.putTransient(e);
        new io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.storage.GranularYamlStorageFormat().save(to, repository.snapshot());
        repository.loadFrom(to.toString());
    }

    private List<String> errors() {
        return lint.lint().stream().filter(f -> f.severity() == LintSeverity.ERROR).map(LintFinding::message).toList();
    }

    private Map<String, String> generated(Path output) throws Exception {
        generateCode.handle(new GenerateCodeCommand(repository.findAllOfType(ProjectEntity.class).getFirst().id(), output.toString(), null, false));
        var files = new TreeMap<String, String>();
        try (var walk = Files.walk(output)) {
            for (var f : walk.filter(Files::isRegularFile).filter(p -> !p.endsWith(".env") /* secrets, at random */).toList()) files.put(output.relativize(f).toString(), Files.readString(f, java.nio.charset.StandardCharsets.ISO_8859_1));
        }
        return files;
    }
}
