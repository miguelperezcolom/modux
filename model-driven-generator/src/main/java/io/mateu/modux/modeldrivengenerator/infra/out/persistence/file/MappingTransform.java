package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/**
 * What a mapping rule does to its source field, from a closed catalog the generator translates to
 * each target language. The model keeps definitions, not code: these replace a hand-written
 * {@code outputExpression} for the transformations an integration needs every day.
 *
 * <p>The {@code argument} of the expression says how:
 * <ul>
 *   <li>{@link #FORMAT_DATE} — a date or date-time to text, with a pattern ({@code yyyyMMdd}).</li>
 *   <li>{@link #PARSE_DATE} — text to a date or date-time, with a pattern.</li>
 *   <li>{@link #SCALE} — a number times 10^n ({@code 2}: euros to cents; {@code -2}: cents to euros).</li>
 *   <li>{@link #TEMPLATE} — text with the source model's fields in braces ({@code Reserva {localizador}}).</li>
 *   <li>{@link #CONSTANT} — always this value.</li>
 *   <li>{@link #DEFAULT} — the source field, or this value when it is empty.</li>
 *   <li>{@link #LOOKUP} — a code to its equivalent, from a table: {@code DBL=DBLK; SGL=SNGK}; {@code *=X}
 *       answers X for any other code, and without it an unknown code is an error (a gap to resolve,
 *       never a guess).</li>
 *   <li>{@link #UPPER}, {@link #LOWER}, {@link #TRIM} — text, no argument.</li>
 * </ul>
 */
public enum MappingTransform {
    FORMAT_DATE,
    PARSE_DATE,
    SCALE,
    TEMPLATE,
    CONSTANT,
    DEFAULT,
    LOOKUP,
    UPPER,
    LOWER,
    TRIM
}
