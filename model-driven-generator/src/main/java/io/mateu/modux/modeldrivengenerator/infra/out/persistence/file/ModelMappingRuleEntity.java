package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import java.util.List;

/**
 * One field of the target, and where it comes from. Fields are named by id at the first level
 * ({@code sourceFieldId}, {@code targetFieldId}) or by path through nested models
 * ({@code sourcePath}, {@code targetPath}: {@code reservations[].roomStay.arrivalDate}, where
 * {@code []} is a list — read: its first element; written: a list of one).
 *
 * @param sourcePath where the value is read, when it is nested (wins over sourceFieldId)
 * @param targetPath where the value is written, when it is nested (wins over targetFieldId)
 */
public record ModelMappingRuleEntity(
        String id,
        String sourceFieldId,
        String targetFieldId,
        List<ModelMappingExpressionEntity> expressions,
        String sourcePath,
        String targetPath
) {

    /** Backward-compatible constructor (pre-path callers and stores). */
    public ModelMappingRuleEntity(String id, String sourceFieldId, String targetFieldId,
                                  List<ModelMappingExpressionEntity> expressions) {
        this(id, sourceFieldId, targetFieldId, expressions, null, null);
    }
}
