package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import java.util.List;

/**
 * How a content may be shared: giving one file its own access list, and links that open it without
 * signing in. A link may expire, be limited to a number of uses (one, for a single-use link), both or
 * neither; these are the most a link of this type may ask for.
 */
public record ContentSharingEntity(
        /** Roles that may share it; empty = whoever sees it. */
        List<String> roleIds,
        /** The longest a link lasts, ISO-8601 ({@code P7D}, {@code PT1H}); null = no limit. */
        String maxDuration,
        /** The most times a link opens; null = no limit. */
        Integer maxUses
) {

    public List<String> roleIds() {
        return roleIds != null ? roleIds : List.of();
    }
}
