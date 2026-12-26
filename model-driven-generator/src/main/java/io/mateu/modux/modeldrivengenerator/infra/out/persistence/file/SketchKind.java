package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/** What a note of a workshop is about, and so what it becomes. */
public enum SketchKind {
    EVENT,
    COMMAND,
    POLICY,
    ACTOR,
    AGGREGATE,
    READ_MODEL,
    EXTERNAL_SYSTEM,
    /** A question or a problem: it becomes nothing by itself. */
    HOTSPOT
}
