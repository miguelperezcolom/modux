package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.decision.vo.DecisionStatus;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

/**
 * An architecture decision record (ADR): what was decided, why, and where it came from. Model
 * elements reference it via {@code decisionIds}, giving in-model traceability from design docs
 * to the spec (checked by referential integrity).
 */
@lombok.Builder(toBuilder = true)
public record DecisionEntity(
        String id,
        String name,
        String decision,
        String rationale,
        DecisionStatus status,
        String source
,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId,
        /** The decisions this one takes the place of: they are superseded from when this one is accepted. */
        List<String> supersedesDecisionIds,
        /** What it makes the model keep to. Checked while the decision stands. */
        List<DecisionRuleEntity> rules
) implements Identifiable {

    /** What was decided before a decision could take the place of another. */
    public DecisionEntity(String id, String name, String decision, String rationale, DecisionStatus status, String source, String projectId) {
        this(id, name, decision, rationale, status, source, projectId, null, null);
    }

    @Override
    public List<DecisionRuleEntity> rules() {
        return rules == null ? List.of() : rules;
    }

    @Override
    public List<String> supersedesDecisionIds() {
        return supersedesDecisionIds == null ? List.of() : supersedesDecisionIds;
    }
}
