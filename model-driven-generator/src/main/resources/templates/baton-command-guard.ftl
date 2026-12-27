package ${project.packageName}.${module.slug}.infra.in.rest;

import ${project.packageName}.${module.slug}.application.out.BatonCommands;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

/** Invoked inside the permission-checked use case. No confirmation endpoint is exposed to the agent. */
@RestControllerAdvice(name = "${jstr(module.slug)}BatonCommandGuard")
public class BatonCommandGuard implements BatonCommands {
    private final JdbcTemplate jdbc;
    private final List<ConfirmationAuthority> authorities;

    public BatonCommandGuard(JdbcTemplate jdbc, List<ConfirmationAuthority> authorities) {
        this.jdbc = jdbc;
        this.authorities = List.copyOf(authorities);
    }

    @Override
    public void require(String operation, String apiVersion, Object command) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("A writable command transaction is required");
        }
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken actor)
                || !actor.isAuthenticated() || blank(actor.getToken().getSubject())
                || blank(actor.getToken().getClaimAsString("iss"))
                || actor.getToken().getExpiresAt() == null || !actor.getToken().getExpiresAt().isAfter(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)
                || !List.of("POST","PUT","PATCH","DELETE").contains(attributes.getRequest().getMethod())
                || authorities.size() != 1) throw denied();
        var request = attributes.getRequest();
        var decision = (BrowserDecision) request.getAttribute(BrowserDecision.class.getName());
        request.removeAttribute(BrowserDecision.class.getName());
<#list approvalRoles as operation, role>
        if ("${jstr(operation)}".equals(operation)
                && (decision == null || decision.requester() == null
                || !actor.getToken().getClaimAsString("iss").equals(decision.requester().issuer())
                || actor.getToken().getSubject().equals(decision.requester().subject())
                || actor.getAuthorities().stream().noneMatch(a -> "ROLE_${jstr(role)}".equals(a.getAuthority()))))
            throw denied();
</#list>
        String key = decision == null ? header(request, "Idempotency-Key") : decision.id();
        String receipt = decision == null ? header(request, "X-Modux-Confirmation") : decision.id();
        var authority = authorities.get(0);
        Target current = authority.authorizeAndLock(actor, operation, command);
        if (current == null || blank(current.tenant()) || blank(current.scope())
                || blank(current.resource()) || blank(current.version())) throw denied();
        Approval approval = decision == null ? authority.approved(receipt) : decision.approval();
        if (approval == null || approval.intent() == null || approval.intent().target() == null
                || blank(approval.intent().target().version()) || blank(approval.approvedBy())
                || approval.expiresAt() == null || !approval.expiresAt().isAfter(Instant.now())) throw denied();

        // On a retry the original transaction can itself have advanced the resource version.
        var expected = new Target(current.tenant(), current.scope(), current.resource(), approval.intent().target().version());
        Intent intent = BatonCommands.intent(actor, operation, apiVersion, command, expected, key);
        if (!intent.equals(approval.intent())) throw denied();
        String keyHash = BatonCommands.hash(List.of(intent.service(), intent.module(), operation, intent.issuer(),
                intent.subject(), current.tenant(), intent.keyHash()));
        String approvalHash = BatonCommands.hash(receipt);
        String intentHash = BatonCommands.hash(intent);
        int inserted = jdbc.update("insert into modux_command_receipt (key_hash, approval_hash, intent_hash, claimed_at)"
                + " values (?, ?, ?, current_timestamp) on conflict do nothing", keyHash, approvalHash, intentHash);
        if (inserted == 0) {
            if (!jdbc.queryForList("select 1 from modux_command_receipt where key_hash = ? and approval_hash = ? and intent_hash = ?",
                    Integer.class, keyHash, approvalHash, intentHash).isEmpty()) throw new Replay();
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        if (!current.equals(expected)) throw new ResponseStatusException(HttpStatus.CONFLICT);
    }

    record BrowserDecision(String id, Approval approval, Requester requester) {}

    private static String header(jakarta.servlet.http.HttpServletRequest request, String name) {
        var headers = request.getHeaders(name);
        String value = headers == null || !headers.hasMoreElements() ? null : headers.nextElement();
        if (value == null || headers.hasMoreElements() || !value.matches("[A-Za-z0-9._~-]{16,200}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return value;
    }

    private static boolean blank(String text) { return text == null || text.isBlank(); }
    private static ResponseStatusException denied() { return new ResponseStatusException(HttpStatus.FORBIDDEN); }

    static final class Replay extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    @ExceptionHandler(Replay.class)
    public ResponseEntity<Void> replay() {
        return ResponseEntity.noContent().header("Idempotency-Replayed", "true").cacheControl(
                org.springframework.http.CacheControl.noStore()).build();
    }
}
