package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatehla;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.catalog.ArchitectureDocument;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.DeprecatedElements;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.FutureElements;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelSnapshot;
import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.GenerateFunctionalAnalysesUseCase;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.ScenarioOutcome;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.Traceability;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.HlaEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ViewDocument;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ReviewProfile;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;


/**
 * Generates the project's design document (HLA) from the loaded model — the human deliverable for
 * the dev team / architecture review, guaranteed in sync with the spec because it is derived from it.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GenerateHlaUseCase {

    final ModelStore repository;

    /**
     * Renders the document for the loaded model.
     *
     * <p>It used to close with a «Qué cambia respecto al sistema» section, computed by diffing a
     * solution branch against the system. That is git's job now that the model lives in the
     * repository — {@code git diff} over one file per element reads better than a rendering of it,
     * and it does not need modux to be running. See {@code docs/design/ide-plugin.md} §4.8.
     */
    public String render() {
        var future = new FutureElements(repository.allElements());
        var planned = states(future, id -> true, spanish());
        if (!future.any()) return HlaDocumentRenderer.render(ModelSnapshot.from(repository)) + planned;
        repository.beginDerived();
        try {
            repository.hideFuture();
            return HlaDocumentRenderer.render(ModelSnapshot.from(repository)) + planned;
        } finally {
            repository.reload();
            repository.endDerived();
        }
    }

    private boolean spanish() {
        return repository.findAllOfType(ProjectEntity.class).stream().findFirst().map(GenerateCodeUseCase::speaksSpanish).orElse(false);
    }

    /** What is planned, apart: nobody should read it as something that is there. And what is on its way out. */
    private String states(FutureElements future, java.util.function.Predicate<String> shown, boolean es) {
        return state(future.planned(), shown, es ? "Previsto\n\nTodavía no está: se dibuja y se comprueba, y no se genera."
                        : "Planned\n\nNot there yet: it is drawn and checked, and nothing is generated for it.")
                + state(new DeprecatedElements(repository.allElements()).told(), shown, es ? "Obsoleto\n\nSigue funcionando, y se va a retirar: nada nuevo debería usarlo."
                        : "Deprecated\n\nIt still works and it is on its way out: nothing new should use it.");
    }

    private static String state(List<FutureElements.Planned> elements, java.util.function.Predicate<String> shown, String title) {
        var names = list(elements, shown);
        return names.isEmpty() ? "" : "\n## " + title + "\n\n" + names + "\n";
    }

    private static String list(List<FutureElements.Planned> elements, java.util.function.Predicate<String> shown) {
        return elements.stream().filter(e -> shown.test(e.id()))
                .map(e -> "- **" + e.name() + "** (" + e.type() + ")" + (e.description() == null ? "" : ": " + e.description().strip().replaceAll("\\s+", " ")))
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    /**
     * The architecture document of the whole system in the chapters of arc42, in {@code folder}:
     * {@code template.md}, written only when it is not there, and {@code architecture.md}, every time.
     */
    @SneakyThrows
    public List<Path> writeArc42(Path folder, Map<String, ScenarioOutcome> outcomes) {
        return writeArc42(folder, outcomes, null);
    }

    /** {@code system}: the generated system, whose containers and environments are drawn; it may not be there. */
    @SneakyThrows
    public List<Path> writeArc42(Path folder, Map<String, ScenarioOutcome> outcomes, Path system) {
        var drawn = system == null ? null : system.resolve(ArchitectureDocument.FILE);
        var architecture = drawn == null || !Files.isRegularFile(drawn) ? "" : Files.readString(drawn);
        var es = spanish();
        var written = new ArrayList<Path>();
        var template = folder.resolve("template.md");
        var ours = Arc42Document.template(repository.findAllOfType(ProjectEntity.class).stream().map(ProjectEntity::name).filter(java.util.Objects::nonNull).findFirst()
                .orElse(es ? "El sistema" : "The system"), es);
        var words = Files.exists(template) ? Files.readString(template) : ours;
        var everything = List.copyOf(repository.allElements());
        var planned = list(new FutureElements(everything).planned(), id -> true);
        var deprecated = list(new DeprecatedElements(everything).told(), id -> true);
        String document;
        repository.beginDerived();
        try {
            repository.hideFuture();
            var elements = List.copyOf(repository.allElements());
            document = new Arc42Document(elements, ModelSnapshot.from(repository), new Traceability(elements, es, outcomes), es,
                    ViewDocument.projectFolder(repository.storePath()), folder, planned, deprecated, architecture).render(words);
        } finally {
            repository.reload();
            repository.endDerived();
        }
        Files.createDirectories(folder);
        if (!Files.exists(template)) written.add(Files.writeString(template, ours));
        written.add(Files.writeString(folder.resolve("architecture.md"), (es
                ? "<!-- Escrito por `mvn modux:arc42` con el modelo y template.md. No editar: tus palabras van en template.md. -->\n\n"
                : "<!-- Written by `mvn modux:arc42` from the model and template.md. Do not edit: your words go in template.md. -->\n\n") + document));
        return written;
    }

    /**
     * One document per HLA of the model in {@code folder}, named after it; what it wrote.
     * {@code outcomes}: what each scenario answered, by {@code useCaseId/scenarioId}.
     */
    @SneakyThrows
    public List<Path> writeEach(Path folder, Map<String, ScenarioOutcome> outcomes) {
        var hlas = repository.findAllOfType(HlaEntity.class);
        if (hlas.isEmpty()) return List.of();
        var elements = repository.allElements();
        var future = new FutureElements(elements);
        var es = spanish();
        var trace = new Traceability(elements, es, outcomes);
        var model = ModelSnapshot.from(repository);
        var document = new HlaDocument(trace, model, es);
        var projectFolder = ViewDocument.projectFolder(repository.storePath());
        Files.createDirectories(folder);
        var written = new ArrayList<Path>();
        var names = new HashSet<String>();
        for (var hla : hlas) {
            var file = folder.resolve(GenerateFunctionalAnalysesUseCase.fileName(hla.name(), hla.id(), names));
            var scope = new HlaScope(hla, elements, projectFolder);
            written.add(Files.writeString(file, document.markdown(hla, scope, projectFolder, folder)
                    + states(future, scope::shows, es)));
            var profiles = hla.reviewProfiles() == null || hla.reviewProfiles().isEmpty()
                    ? List.of(ReviewProfile.TOGAF) : hla.reviewProfiles();
            if (profiles.stream().anyMatch(java.util.Objects::isNull)) {
                throw new IllegalArgumentException("Empty review profile for HLA " + hla.id());
            }
            for (var profile : profiles.stream().distinct().toList()) {
                var base = file.getFileName().toString().replaceFirst("\\.md$", "");
                var target = folder.resolve(base + "." + profile.name().toLowerCase(Locale.ROOT) + ".html");
                var review = new PrintReview(trace, model, es, hla, scope, projectFolder, new StringBuilder());
                written.add(Files.writeString(target, review.render(profile)));
                if (profile == ReviewProfile.LIFECYCLE) {
                    written.add(Files.writeString(folder.resolve(base + ".lifecycle.json"),
                            LifecycleTrace.json(trace, model, hla, scope)));
                }
            }
        }
        return written;
    }

    /** Renders and writes the document to the given path (e.g. next to the generated code). */
    @SneakyThrows
    public Path writeTo(Path target) {
        var markdown = render();
        Files.createDirectories(target.toAbsolutePath().getParent());
        Files.writeString(target, markdown);
        // the caller says where it went (the Maven goal logs it once, in its own words)
        log.debug("HLA document written to {}", target.toAbsolutePath());
        return target;
    }
}
