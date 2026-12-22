package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/** A field a query searches text in, and how much a word found there counts (MEDIUM when it does not say). */
public record SearchFieldEntity(
        /** The name of a text field of the model the rows have. */
        String field,
        Weight weight
) {
    public enum Weight { HIGH, MEDIUM, LOW }
}
