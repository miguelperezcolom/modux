package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import io.mateu.modux.modeldrivengenerator.domain.aggregates.gateway.vo.GatewayAuthType;
import io.mateu.modux.modeldrivengenerator.domain.shared.Identifiable;

import java.util.List;

public record GatewayEntity(
        String id,
        String name,
        String serviceId,
        String baseUrl,
        GatewayAuthType authType,
        String authUsername,
        String authPassword,
        String authApiKeyHeaderName,
        String authBearerToken,
        String authOAuth2ClientId,
        String authOAuth2ClientSecret,
        String authOAuth2TokenUrl,
        String authOAuth2Scopes,
        List<GatewayOperationEntity> operations,
        boolean rateLimitEnabled,
        Integer rateLimitRequestsPerSecond,
        Integer rateLimitBurstSize,
        boolean corsEnabled,
        String corsAllowedOrigins,
        Long globalTimeoutMs
,
        /** The project this element belongs to (selection scoping; null = legacy, claimed on open). */
        String projectId,
        /** How its generated test double answers, beyond a sample of each operation's output (see {@link GatewayTestBehaviourEntity}). */
        List<GatewayTestBehaviourEntity> testDouble,
        IntegrationPolicyEntity integrationPolicy
) implements Identifiable {

    /** Backward-compatible constructor (pre-testDouble callers and stores). */
    public GatewayEntity(String id, String name, String serviceId, String baseUrl, GatewayAuthType authType,
                         String authUsername, String authPassword, String authApiKeyHeaderName,
                         String authBearerToken, String authOAuth2ClientId, String authOAuth2ClientSecret,
                         String authOAuth2TokenUrl, String authOAuth2Scopes, List<GatewayOperationEntity> operations,
                         boolean rateLimitEnabled, Integer rateLimitRequestsPerSecond, Integer rateLimitBurstSize,
                         boolean corsEnabled, String corsAllowedOrigins, Long globalTimeoutMs, String projectId) {
        this(id, name, serviceId, baseUrl, authType, authUsername, authPassword, authApiKeyHeaderName,
                authBearerToken, authOAuth2ClientId, authOAuth2ClientSecret, authOAuth2TokenUrl, authOAuth2Scopes,
                operations, rateLimitEnabled, rateLimitRequestsPerSecond, rateLimitBurstSize, corsEnabled,
                corsAllowedOrigins, globalTimeoutMs, projectId, null);
    }

    /** Backward-compatible constructor for gateways without an integration policy. */
    public GatewayEntity(String id, String name, String serviceId, String baseUrl, GatewayAuthType authType,
                         String authUsername, String authPassword, String authApiKeyHeaderName,
                         String authBearerToken, String authOAuth2ClientId, String authOAuth2ClientSecret,
                         String authOAuth2TokenUrl, String authOAuth2Scopes, List<GatewayOperationEntity> operations,
                         boolean rateLimitEnabled, Integer rateLimitRequestsPerSecond, Integer rateLimitBurstSize,
                         boolean corsEnabled, String corsAllowedOrigins, Long globalTimeoutMs, String projectId,
                         List<GatewayTestBehaviourEntity> testDouble) {
        this(id, name, serviceId, baseUrl, authType, authUsername, authPassword, authApiKeyHeaderName,
                authBearerToken, authOAuth2ClientId, authOAuth2ClientSecret, authOAuth2TokenUrl, authOAuth2Scopes,
                operations, rateLimitEnabled, rateLimitRequestsPerSecond, rateLimitBurstSize, corsEnabled,
                corsAllowedOrigins, globalTimeoutMs, projectId, testDouble, null);
    }
}
