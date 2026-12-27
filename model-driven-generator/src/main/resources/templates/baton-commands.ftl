package ${project.packageName}.${module.slug}.application.out;

import com.fasterxml.jackson.databind.json.JsonMapper;
import java.time.Instant;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** A trusted service-side decision, made inside the same transaction as the command. */
public interface BatonCommands {
    void require(String operation, String apiVersion, Object command);

    /** Implement in the custom module. Never resolve a tenant or a grant from unchecked request headers. */
    interface ConfirmationAuthority {
        /** Reauthorize and lock the current resource or creation scope, including on retries. */
        Target authorizeAndLock(JwtAuthenticationToken actor, String operation, Object command);

        /** Return the immutable approved intent from the human confirmation store, or null if absent or revoked. */
        Approval approved(String receipt);

        /** Check the original requester against current authoritative grants and return the exact
         * effect. Called on submission with that person and on review with the second actor.
         * The review actor also needs independent access to this locked target. */
        default String independentReview(JwtAuthenticationToken actor, String operation, Object command,
                                         Target target, Requester requester) {
            return null;
        }

        /** Explicit opt-in for interactive self-confirmation. Return the complete human-readable
         * effect, or null when the operation requires an independent reviewer. */
        default String selfReview(JwtAuthenticationToken actor, String operation, Object command, Target target) {
            return null;
        }
    }

    record Requester(String issuer, String subject) {
        @Override public String toString() { return "Requester[redacted]"; }
    }

    record Target(String tenant, String scope, String resource, String version) {
        @Override public String toString() { return "Target[redacted]"; }
    }

    record Intent(String service, String module, String operation, String apiVersion, String issuer,
                  String subject, Target target, String payloadHash, String keyHash) {
        private static final JsonMapper JSON = JsonMapper.builder().findAndAddModules()
                .enable(com.fasterxml.jackson.databind.MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
                .enable(com.fasterxml.jackson.databind.SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).build();
        @Override public String toString() { return "Intent[redacted]"; }
    }

    record Approval(Intent intent, String approvedBy, Instant expiresAt) {
        @Override public String toString() { return "Approval[redacted]"; }
    }

    /** The trusted confirmation flow uses this same factory on the original typed command and verified actor. */
    static Intent intent(JwtAuthenticationToken actor, String operation, String apiVersion,
                         Object command, Target target, String idempotencyKey) {
        var token = actor.getToken();
        return new Intent("${jstr(service.id)}", "${jstr(module.slug)}", operation, apiVersion,
                token.getClaimAsString("iss"), token.getSubject(), target, hash(command), hash(idempotencyKey));
    }

    static String hash(Object value) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(Intent.JSON.writeValueAsBytes(value)));
        } catch (java.security.NoSuchAlgorithmException | com.fasterxml.jackson.core.JsonProcessingException failure) {
            throw new IllegalStateException("Cannot bind command intent");
        }
    }
}
