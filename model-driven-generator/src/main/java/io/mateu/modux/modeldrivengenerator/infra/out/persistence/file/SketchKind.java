package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/** What a note of a workshop or a story is about, and so what it becomes. */
public enum SketchKind {
    EVENT,
    COMMAND,
    POLICY,
    ACTOR,
    AGGREGATE,
    READ_MODEL,
    EXTERNAL_SYSTEM,
    /** What a story is told with: a paper, a call, a thing. It becomes a model. */
    WORK_OBJECT,
    /** A question or a problem: it becomes nothing by itself. */
    HOTSPOT
}
