package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.queryservice.vo.QueryCardinality;

public record QueryOperationEntity(
        String id,
        String name,
        String description,
        String inputModelId,
        /** {@code responseModelId}: what the editor wrote in the listing of an aggregate up to 0.6.8. */
        @com.fasterxml.jackson.annotation.JsonAlias("responseModelId") String outputModelId,
        QueryCardinality cardinality,
        /**
         * Group the rows by this field of the read model: one row per value, with how many rows it
         * stands for and the sum of every numeric field (a panel: entries sold and revenue per concert).
         */
        String groupBy,
        /** Only the rows where {@code field=value} (several joined by {@code ,}), e.g. {@code estado=CONFIRMADA}. */
        String filter,
        /**
         * Where its text search looks, and how much each field counts. Every word has to be found,
         * whatever its accents and its ending, and the best matches come first. Without it, the
         * listing keeps the rows that contain the text as it is written.
         */
        java.util.List<SearchFieldEntity> searchFields,
        /** The language of the texts it searches; without it, the one of the project. */
        SearchLanguage searchLanguage
) {

    /** Backward-compatible constructor (pre-search callers and stores). */
    public QueryOperationEntity(String id, String name, String description, String inputModelId,
                                String outputModelId, QueryCardinality cardinality, String groupBy, String filter) {
        this(id, name, description, inputModelId, outputModelId, cardinality, groupBy, filter, null, null);
    }

    /** Backward-compatible constructor (pre-groupBy callers and stores). */
    public QueryOperationEntity(String id, String name, String description, String inputModelId,
                                String outputModelId, QueryCardinality cardinality) {
        this(id, name, description, inputModelId, outputModelId, cardinality, null, null, null, null);
    }
}
