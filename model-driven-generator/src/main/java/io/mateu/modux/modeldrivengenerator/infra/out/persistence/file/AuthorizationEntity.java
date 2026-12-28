package io.mateu.modux.modeldrivengenerator.infra.out.persistence.file;

import java.util.List;

/**
 * Where permissions come from. Without it, or with {@code PROVIDER_ROLES}, the identity provider's
 * roles are the ones the use cases check, as always.
 *
 * <p>With {@code LOCAL_PERMISSIONS} the provider authenticates and nothing else. The API gateway checks
 * its token, asks the Access service for the permissions of that subject and passes inwards a
 * short-lived token of its own; the services trust only that one.
 */
@lombok.Builder(toBuilder = true)
public record AuthorizationEntity(
        AuthorizationMode mode,
        /** Who authenticates people. */
        String identityProviderId,
        /** The audience the provider's access tokens must carry to come in through the gateway. */
        String externalAudience,
        /** The Access service, when it is one of this model's own. */
        String accessServiceId,
        /** The Access service, when it is already deployed: its base URL. */
        String accessServiceUrl,
        /** Where accounts, teams and roles are managed: the shell links or mounts it. */
        String administrationUrl,
        /** The {@code iss} of the internal tokens: what identifies the gateway to the services. */
        String tokenIssuer,
        /**
         * Where an API gateway that is not generated here publishes its signing keys (a JWK set).
         * Without it, modux generates the gateway.
         */
        String externalGatewayJwksUrl,
        /** permissions.json files of contexts deployed elsewhere, relative to the model's folder: they join this system's catalog. */
        List<String> importedCatalogs,
        /**
         * Nobody signs in with a password alone: whoever has no second factor sets one up before coming in.
         * It goes in the realm modux generates, so only the project that has the Access service says it.
         */
        Boolean secondFactor
) {
    public AuthorizationEntity {
        if (importedCatalogs == null) importedCatalogs = List.of();
    }

    public boolean local() {
        return mode == AuthorizationMode.LOCAL_PERMISSIONS;
    }
}
