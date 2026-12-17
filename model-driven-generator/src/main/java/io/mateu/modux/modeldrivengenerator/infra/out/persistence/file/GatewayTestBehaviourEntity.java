package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

/**
 * How the generated test double of a gateway answers one of its operations, beyond the default
 * (a sample of the operation's output model): a fixed answer ({@code body}, {@code status}) or a
 * failure, optionally only when the request matches ({@code whenPathContains},
 * {@code whenBodyContains}, {@code whenQueryIs}). Declared behaviours win over the default; among them, the first
 * declared wins.
 *
 * <pre>
 * testDouble:
 *   - {operation: upsertContact, status: 201, body: '{"id": "003E2E000001", "success": true}'}
 *   - {operation: upsertContact, whenBodyContains: falla, status: 503, body: Salesforce no disponible}
 * </pre>
 */
@lombok.Builder(toBuilder = true)
public record GatewayTestBehaviourEntity(
        /** The operation's name (as in the gateway). */
        String operation,
        /** Only when the request path contains this. */
        String whenPathContains,
        /** Only when the request body contains this. */
        String whenBodyContains,
        /** The status answered; null = the default (201 for a POST, 200 otherwise). */
        Integer status,
        /** The body answered: JSON or plain text; WireMock templating ({{request.pathSegments.[2]}}) works. */
        String body,
        /** Only when a query parameter has this value: {@code corporateIds=8}. */
        String whenQueryIs
) {
    /** Backward-compatible constructor (pre-whenQueryIs callers). */
    public GatewayTestBehaviourEntity(String operation, String whenPathContains, String whenBodyContains,
                                      Integer status, String body) {
        this(operation, whenPathContains, whenBodyContains, status, body, null);
    }
}
