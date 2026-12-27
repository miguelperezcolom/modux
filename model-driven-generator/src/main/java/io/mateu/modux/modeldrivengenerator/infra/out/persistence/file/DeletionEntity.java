package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/** How the rows of an aggregate's screen are deleted, when «Delete» alone does not say what happens. */
public record DeletionEntity(
        /** What the button says instead of Delete: Withdraw, Discard. */
        String title,
        /** What is asked before doing it. */
        String confirm,
        /**
         * A use case that takes the row's id and tells what doing it would change. It is run first, and
         * its answer is shown in the confirmation. It must not change anything.
         */
        String previewUseCaseId
) {
}
