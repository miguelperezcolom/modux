package io.mateu.modux.modeldrivengenerator.application.usecases.project.importasyncapi;

/**
 * @param asConsumer the contract is the OTHER side's (the producer's, as a provider publishes it):
 *                   what it sends, this context receives — a subscription — and what it receives,
 *                   this context sends. False: the contract describes this context itself.
 */
public record ImportAsyncApiCommand(String boundedContextId, String filePath, boolean asConsumer) {

    public ImportAsyncApiCommand(String boundedContextId, String filePath) {
        this(boundedContextId, filePath, false);
    }
}
