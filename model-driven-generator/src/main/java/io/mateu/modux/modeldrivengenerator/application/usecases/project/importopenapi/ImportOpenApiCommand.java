package io.mateu.modux.modeldrivengenerator.application.usecases.project.importopenapi;

import java.util.List;

/**
 * @param operations only these operations (operationId or {@code METHOD /path}) and the models they
 *                   reach; null or empty imports the whole spec
 */
public record ImportOpenApiCommand(String serviceId, String filePath, List<String> operations) {

    public ImportOpenApiCommand(String serviceId, String filePath) {
        this(serviceId, filePath, null);
    }
}
