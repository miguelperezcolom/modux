package io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf;

import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.FunctionalAnalysisEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEntity;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** Writes the document of each functional analysis of the model. It needs no design: it is there before it. */
@Service
@RequiredArgsConstructor
public class GenerateFunctionalAnalysesUseCase {

    final ModelStore repository;

    /** Before anything has been tested. */
    public List<Path> writeTo(Path folder) {
        return writeTo(folder, Map.of());
    }

    /**
     * One document per analysis in {@code folder}, named after it; what it wrote.
     * {@code outcomes}: what each scenario answered, by {@code useCaseId/scenarioId}.
     */
    @SneakyThrows
    public List<Path> writeTo(Path folder, Map<String, ScenarioOutcome> outcomes) {
        var analyses = repository.findAllOfType(FunctionalAnalysisEntity.class);
        if (analyses.isEmpty()) return List.of();
        var es = repository.findAllOfType(ProjectEntity.class).stream().findFirst().map(GenerateCodeUseCase::speaksSpanish).orElse(false);
        var document = new FunctionalAnalysisDocument(new Traceability(repository.allElements(), es, outcomes), repository.allElements(), es);
        Files.createDirectories(folder);
        var written = new ArrayList<Path>();
        var names = new HashSet<String>();
        for (var analysis : analyses) {
            written.add(Files.writeString(folder.resolve(fileName(analysis.name(), analysis.id(), names)), document.markdown(analysis)));
        }
        return written;
    }

    /** A document is called as what it is about, or by its id when another one already is. */
    public static String fileName(String name, String id, java.util.Set<String> taken) {
        var slug = slug(name);
        if (slug.isEmpty() || !taken.add(slug)) taken.add(slug = slug(id));
        return slug + ".md";
    }

    private static String slug(String name) {
        return name == null ? "" : Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }
}
