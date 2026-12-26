package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/**
 * How long a workflow's TIMER step waits: either a {@code duration} counted from when the step
 * starts, or a moment from the process data ({@code date}) moved by an {@code offset}, at a time of
 * day, in a zone. It becomes EventConductor's TIMER {@code duration} or {@code until}.
 *
 * @param duration ISO-8601 duration ({@code PT72H}, {@code P3D}); exclusive with {@code date}
 * @param date a template rendering to an ISO date or date-time ({@code ${depositDueDate}})
 * @param offset ISO-8601 offset added to the date, may be negative ({@code -P3D})
 * @param at time of day set after the offset ({@code 09:00})
 * @param zone IANA zone or a template rendering to one ({@code ${propertyZone}})
 * @param ifPast {@code fire} (default: the moment passed, the timer completes at once) or {@code timeout}
 */
@lombok.Builder(toBuilder = true)
public record WorkflowTimerEntity(String duration, String date, String offset, String at, String zone,
                                  String ifPast) {
}
