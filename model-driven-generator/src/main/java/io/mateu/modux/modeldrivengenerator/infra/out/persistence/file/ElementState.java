package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/** Where an element is in its life. Without one it is there today (docs/design/element-state.md). */
public enum ElementState {
    /** Planned: it is drawn and checked, and the system is generated as if it were not in the model. */
    FUTURE,
    /** On its way out: it is generated as always and marked, so that whoever still uses it finds out. */
    DEPRECATED
}
