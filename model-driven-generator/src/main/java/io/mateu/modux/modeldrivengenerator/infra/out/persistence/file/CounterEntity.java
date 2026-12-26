package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import java.util.Map;

/**
 * A derived read model kept by counting (X-21): a projection whose source is an aggregate and that
 * declares a {@code counter} adds up, per key (and per day of a date range), what every row of the
 * aggregate contributes, in the same transaction that saves the row. Stock per item, availability
 * per class and day, seats per show.
 *
 * @param key read-model field → aggregate field it takes its value from (the row's identity in the
 *     read model besides the day); a blank value means the field of the same name
 * @param days the date fan-out: each day of the aggregate's range is a row of its own (optional)
 * @param measures read-model field → what one aggregate row adds: an integer or decimal field of the
 *     aggregate, or a number ({@code 1} counts rows)
 * @param when the condition (the comparison language of invariants) under which a row counts
 *     ({@code status != 'CANCELLED'}); empty: every row counts
 */
@lombok.Builder(toBuilder = true)
public record CounterEntity(Map<String, String> key, CounterDaysEntity days, Map<String, String> measures, String when) {

    public CounterEntity {
        if (key == null) key = Map.of();
        if (measures == null) measures = Map.of();
    }

    /**
     * The date fan-out of a counter.
     *
     * @param field the read model's date field (one row per day)
     * @param from the aggregate's first date ({@code pickUp}), or the name of a dateRange field
     *     alone (its From/To halves)
     * @param to the aggregate's last date ({@code dropOff})
     * @param exclusive whether {@code to} itself does not count (a night stay, a rental returned that
     *     morning); default false
     */
    public record CounterDaysEntity(String field, String from, String to, Boolean exclusive) {
    }
}
