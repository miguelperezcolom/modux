package ${project.packageName}.${module.slug}.application.out;

import ${project.packageName}.${module.slug}.application.mappers.Payloads;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Who keeps each thing this service takes over from a system that was already there. At the beginning it is
 * kept there, and here there is a copy nobody can change; from the day it is turned, it is kept here and
 * what still changes there is ignored. Each one is turned on its own, and can be turned back.
 */
public interface Takeover {

    /** What is copied while it is kept somewhere else. */
    public interface Copy {

        String name();

        /** The system it is kept in until it is turned. */
        String system();

        /** Every row there against what there is here. */
        Differences differences();

        /** Every row there is copied again, and what is not there any more goes. */
        Again again();

        /** What has happened there: it is copied, unless it is kept here by now. */
        void told(Payloads.Change change);

        /** Something it points to has arrived: the field that was waiting for it. */
        void point(long id, String field, long to);
    }

    /**
     * @param theirs, ours what each side says of the fields that are not the same
     * @param why          what is wrong with a row that cannot be copied
     */
    public record Difference(String key, Kind kind, Map<String, Object> theirs, Map<String, Object> ours, String why) {
        public enum Kind { ONLY_THERE, ONLY_HERE, NOT_THE_SAME, CANNOT_BE_COPIED }
    }

    /** @param first some of them; {@code count} says how many there are */
    public record Differences(long rows, long count, List<Difference> first) {
    }

    /** @param failed the ones that could not be copied: with any, nothing goes, because nobody knows what they are */
    public record Again(long copied, long failed) {
    }

    /** @param ignoredAt the last time something changed there after it was turned: somebody still uses it */
    public record State(String name, String system, boolean here, LocalDateTime since, long waiting, long ignored, LocalDateTime ignoredAt) {
    }

    /** How each one goes. */
    List<State> states();

    State state(Copy copy);

    Copy copy(String name);

    /** From now on it is kept here, or there. In a transaction. */
    void turn(String name, boolean here);
}
