package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

/**
 * Something the system has to do (functional) or how well it has to do it (non-functional), as the
 * business asked for it, and what of the design resolves it. It generates no code. Whether it is
 * resolved is worked out from what it names, never written down.
 */
@lombok.Builder(toBuilder = true)
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record RequirementEntity(
        String id,
        /** What it asks for, in a line. */
        String name,
        /** What the business calls it (RF-07). It is recognised by this when its document is read again. */
        String code,
        /** FUNCTIONAL (default) or NON_FUNCTIONAL. */
        RequirementKind kind,
        /** Non-functional: what about — performance, security, availability, legal… */
        String category,
        /** The whole of it, in the words of the business. */
        String description,
        /** How it is known to be met, with its figures: «95 % of the payments answer in under 500 ms». */
        String criterion,
        /** What resolves it: any elements — use cases, services, gateways, decisions… */
        List<String> resolvedByIds,
        /** Where the proof is when it is not a test of the system: a load test, an audit. */
        String evidence,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId
) implements Identifiable {

    public List<String> resolvedByIds() {
        return resolvedByIds == null ? List.of() : resolvedByIds;
    }

    public boolean nonFunctional() {
        return kind == RequirementKind.NON_FUNCTIONAL;
    }
}
