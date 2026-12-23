package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/**
 * In what order a subscription does what it is told, whatever the order it is told in: the messages of
 * one thing (a booking, an account) carry a number that says which goes first.
 */
public record SubscriptionOrderingEntity(
        /** The field that says what it is about: order is kept among those of the same one. */
        String keyField,
        /** The field with its number: a version, a sequence. */
        String sequenceField,
        Mode mode,
        /** With CONSECUTIVE, the number of the first one; 1 when it is not said. */
        Integer startsAt,
        /** With CONSECUTIVE, how long the missing one is waited for; without it, for as long as it takes. */
        Integer waitSeconds
) {
    public enum Mode {
        /** Only what is newer than the last one done: for messages that say how something is now. */
        LATEST,
        /** One after another, without gaps: what comes early waits for what is missing. */
        CONSECUTIVE
    }
}
