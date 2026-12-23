package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import java.util.List;

/**
 * How the number the system gives to a new row is written.
 *
 * @param pattern {@code {scope}-{yyyy}-{n:6}}: {@code {n}} is the number ({@code {n:6}}, with zeros up to six),
 *                {@code {yyyy}}, {@code {yy}}, {@code {MM}} and {@code {dd}} the business date, {@code {scope}} the scope of the
 *                row and {@code {field}} what another field of it says. Without it, the number alone.
 * @param per     what starts from 1 on its own: SCOPE, YEAR, MONTH, or a field. Without it, each scope when
 *                the aggregate has them, or a single series.
 */
public record NumberingEntity(String pattern, List<String> per) {
}
