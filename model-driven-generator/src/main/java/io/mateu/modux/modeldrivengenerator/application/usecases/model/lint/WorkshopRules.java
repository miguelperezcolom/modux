package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SketchKind;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.SketchNoteEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.StoryEntity;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.WorkshopEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** What a workshop or a story left open. Only advice: a sketch is not a mistake, and it stops nothing. */
public final class WorkshopRules {

    private WorkshopRules() {
    }

    public static List<LintFinding> check(Collection<?> elements) {
        var findings = new ArrayList<LintFinding>();
        for (var element : elements) {
            if (element instanceof StoryEntity story) {
                // what another system does is not a use case of ours, so nobody has to convert it
                var others = story.notes().stream().filter(n -> n.kind() == SketchKind.EXTERNAL_SYSTEM).map(SketchNoteEntity::id).toList();
                var pending = story.notes().stream().filter(SketchNoteEntity::sketch).count()
                        + story.sentences().stream().filter(s -> s.sketch() && !others.contains(s.actorNoteId())).count();
                if (pending > 0) {
                    findings.add(new LintFinding("story-sketches", LintSeverity.INFO, "Story", story.id(), story.name(),
                            "Notes and sentences that are not in the model yet: " + pending + ". Convert them, or leave them as they are if they only explain."));
                }
            }
            if (!(element instanceof WorkshopEntity workshop)) continue;
            var open = workshop.notes().stream().filter(n -> n.sketch() && n.kind() == SketchKind.HOTSPOT).toList();
            var sketches = workshop.notes().stream().filter(n -> n.sketch() && n.kind() != SketchKind.HOTSPOT).count();
            if (!open.isEmpty()) {
                findings.add(new LintFinding("workshop-open-hotspots", LintSeverity.INFO, "Workshop", workshop.id(), workshop.name(),
                        "Questions still open: " + open.size() + ". The first one: " + open.get(0).text()));
            }
            if (sketches > 0) {
                findings.add(new LintFinding("workshop-sketches", LintSeverity.INFO, "Workshop", workshop.id(), workshop.name(),
                        "Notes that are not in the model yet: " + sketches + ". Convert them, or delete those that are not needed."));
            }
        }
        return findings;
    }
}
