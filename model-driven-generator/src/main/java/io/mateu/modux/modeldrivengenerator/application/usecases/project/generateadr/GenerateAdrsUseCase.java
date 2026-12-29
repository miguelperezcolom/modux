package io.mateu.modux.modeldrivengenerator.application.usecases.project.generateadr;

import io.mateu.modux.modeldrivengenerator.application.out.store.ModelStore;
import io.mateu.modux.modeldrivengenerator.application.usecases.model.Decisions;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.GenerateFunctionalAnalysesUseCase;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.Traceability;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.domain.aggregates.decision.vo.DecisionStatus;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.DecisionEntity;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ProjectEntity;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.Traceability.text;

/** Writes the architecture decisions of the model as the ADR files other tools and people expect, one each, with an index. */
@Service
@RequiredArgsConstructor
public class GenerateAdrsUseCase {

    /** The first line of what modux writes: only those files are written again or removed. */
    private static final String OURS = "<!-- modux:adr";

    final ModelStore repository;

    /**
     * What it wrote in {@code folder}. The file of a decision that is gone, or has another name, is removed;
     * a file somebody wrote is never touched: if one is in the way, nothing is written.
     */
    @SneakyThrows
    public List<Path> writeTo(Path folder) {
        var es = repository.findAllOfType(ProjectEntity.class).stream().findFirst().map(GenerateCodeUseCase::speaksSpanish).orElse(false);
        var documents = documents(repository.allElements(), es);
        var before = new ArrayList<Path>();
        if (Files.isDirectory(folder)) try (var files = Files.list(folder)) {
            files.filter(f -> f.getFileName().toString().endsWith(".md") && Files.isRegularFile(f)).forEach(before::add);
        }
        var theirs = new ArrayList<String>();
        for (var file : before) {
            // where Adr.md and adr.md are the same file, so they are here
            var name = documents.keySet().stream().filter(n -> n.equalsIgnoreCase(file.getFileName().toString())).findFirst();
            if (name.isPresent() && !ours(file)) theirs.add(file.getFileName().toString());
        }
        if (!theirs.isEmpty()) throw new IllegalStateException(folder + " already has files modux did not write: " + String.join(", ", theirs.stream().sorted().toList())
                + ". Move them, or write to another folder");
        for (var file : before) if (!documents.containsKey(file.getFileName().toString()) && ours(file)) Files.delete(file);
        if (documents.isEmpty()) return List.of();
        Files.createDirectories(folder);
        var written = new ArrayList<Path>();
        for (var d : documents.entrySet()) written.add(Files.writeString(folder.resolve(d.getKey()), d.getValue()));
        return written;
    }

    @SneakyThrows
    private static boolean ours(Path file) {
        // not every file of somebody else is UTF-8
        return new String(Files.readAllBytes(file), java.nio.charset.StandardCharsets.ISO_8859_1).startsWith(OURS);
    }

    private static Map<String, String> documents(Collection<?> elements, boolean es) {
        var decisions = new Decisions(elements);
        var out = new LinkedHashMap<String, String>();
        if (decisions.all().isEmpty()) return out;
        var trace = new Traceability(elements, es, Map.of());
        var files = new LinkedHashMap<String, String>();
        Set<String> taken = new HashSet<>(Set.of("readme"));
        for (var d : decisions.all()) files.put(d.id(), GenerateFunctionalAnalysesUseCase.fileName(d.name(), d.id(), taken));

        var head = OURS + (es ? ": lo escribe `mvn modux:adr` con el modelo. No editar. -->\n\n" : ": written by `mvn modux:adr` from the model. Do not edit. -->\n\n");
        var index = new StringBuilder(head).append(es ? "# Decisiones de arquitectura\n\n| Decisión | Estado |\n|---|---|\n" : "# Architecture decisions\n\n| Decision | Status |\n|---|---|\n");
        for (var d : decisions.all()) {
            index.append("| ").append(link(d, files)).append(" | ").append(status(d, decisions, files, es)).append(" |\n");
            var md = new StringBuilder(head).append("# ").append(title(d)).append("\n\n");
            section(md, es ? "Estado" : "Status", status(d, decisions, files, es));
            section(md, es ? "Decisión" : "Decision", prose(d.decision()));
            section(md, es ? "Por qué" : "Why", prose(d.rationale()));
            section(md, es ? "Se comprueba" : "What is checked", d.rules().stream().map(r -> Decisions.words(r, id -> text(trace.plainName(id)), es))
                    .filter(s -> !s.isEmpty()).map(s -> "- " + s + ".").collect(Collectors.joining("\n")));
            section(md, es ? "Sustituye a" : "Supersedes", d.supersedesDecisionIds().stream().distinct()
                    .map(id -> decisions.all().stream().filter(x -> x.id().equals(id)).findFirst().map(x -> "- " + link(x, files)).orElse("- " + text(id))).collect(Collectors.joining("\n")));
            section(md, es ? "Se apoyan en ella" : "What rests on it", decisions.citedBy(d.id()).stream().filter(Identifiable.class::isInstance)
                    .map(e -> "- " + trace.named(((Identifiable) e).id())).sorted().collect(Collectors.joining("\n")));
            section(md, es ? "De dónde sale" : "Where it comes from", d.source() == null || d.source().startsWith("modux:") ? "" : prose(d.source()));
            out.put(files.get(d.id()), md.toString().stripTrailing() + "\n");
        }
        out.put("README.md", index.toString());
        return out;
    }

    private static void section(StringBuilder md, String title, String body) {
        if (!body.isBlank()) md.append("## ").append(title).append("\n\n").append(body).append("\n\n");
    }

    private static String status(DecisionEntity d, Decisions decisions, Map<String, String> files, boolean es) {
        var status = decisions.status(d);
        if (status == null) return "—";
        var by = status != DecisionStatus.SUPERSEDED ? "" : decisions.successors(d.id()).stream().map(x -> link(x, files)).collect(Collectors.joining(", "));
        return switch (status) {
            case PROPOSED -> es ? "Propuesta" : "Proposed";
            case ACCEPTED -> es ? "Aceptada" : "Accepted";
            case DEPRECATED -> es ? "Retirada" : "Deprecated";
            case SUPERSEDED -> (es ? "Sustituida" : "Superseded") + (by.isEmpty() ? "" : (es ? " por " : " by ") + by);
        };
    }

    private static String link(DecisionEntity d, Map<String, String> files) {
        return "[" + title(d) + "](" + files.get(d.id()) + ")";
    }

    private static String title(DecisionEntity d) {
        return text(d.name() == null || d.name().isBlank() ? d.id() : d.name());
    }

    /** Its paragraphs stay. */
    private static String prose(String s) {
        return s == null ? "" : java.util.Arrays.stream(s.strip().split("\\R\\s*\\R")).map(Traceability::text).collect(Collectors.joining("\n\n"));
    }
}
