package ${project.packageName}.${module.slug}.infra.in.rest;

import ${project.packageName}.${module.slug}.application.out.BatonCommands;
import ${project.packageName}.${module.slug}.application.out.BatonCommands.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.*;

class BatonCommandGuardTest {
    private static final String TEST_OPERATION = "external-" + UUID.randomUUID();
    private static final String KEY = UUID.randomUUID().toString();
    private static final String RECEIPT = UUID.randomUUID().toString();
    private record Cancel(String id, int quantity) {}
    private final Cancel command = new Cancel("order-7", 2);
    private final DriverManagerDataSource source = new DriverManagerDataSource(
            "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000");
    private final JdbcTemplate jdbc = new JdbcTemplate(source);
    private final TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(source));
    private Target target = new Target("tenant", "store-1", command.id(), "10");
    private Approval approval;
    private final ConfirmationAuthority authority = new ConfirmationAuthority() {
        public Target authorizeAndLock(JwtAuthenticationToken actor, String operation, Object body) { return target; }
        public Approval approved(String receipt) { return RECEIPT.equals(receipt) ? approval : null; }
    };

    private JwtAuthenticationToken actor(String subject) {
        return new JwtAuthenticationToken(Jwt.withTokenValue("fixture").header("alg", "RS256")
                .claim("iss", "https://issuer.example").subject(subject).expiresAt(Instant.now().plusSeconds(120)).build(), List.of());
    }

    private void request(String subject, String key, String receipt) {
        var request = new MockHttpServletRequest("POST", "/v1/orders/cancel");
        if (key != null) request.addHeader("Idempotency-Key", key);
        if (receipt != null) request.addHeader("X-Modux-Confirmation", receipt);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        SecurityContextHolder.getContext().setAuthentication(actor(subject));
    }

    @BeforeEach
    void prepare() {
        jdbc.execute("create table modux_command_receipt(key_hash varchar(64) primary key, approval_hash varchar(64) unique not null, intent_hash varchar(64) not null, claimed_at timestamp not null)");
        jdbc.execute("create table cancellations(id varchar(64), quantity integer)");
        approval = new Approval(BatonCommands.intent(actor("alice"), TEST_OPERATION, "v1", command, target, KEY),
                "reviewer", Instant.now().plusSeconds(60));
        request("alice", KEY, RECEIPT);
    }

    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
        SecurityContextHolder.clearContext();
    }

    private void cancel(Cancel body, boolean fail) {
        // Recreate the adapter on every attempt. Only the database may remember a prior execution.
        var guard = new BatonCommandGuard(jdbc, List.of(authority));
        tx.executeWithoutResult(status -> {
            guard.require(TEST_OPERATION, "v1", body);
            jdbc.update("insert into cancellations values (?, ?)", body.id(), body.quantity());
            if (fail) throw new IllegalStateException("rollback");
        });
    }

    private int count(String table) { return jdbc.queryForObject("select count(*) from " + table, Integer.class); }

    @Test
    void rollbackReleasesClaimAndReplayReauthorizesWithoutRepeatingTheMutation() {
        assertThatThrownBy(() -> cancel(command, true)).hasMessage("rollback");
        assertThat(count("cancellations")).isZero();
        assertThat(count("modux_command_receipt")).isZero();
        cancel(command, false);
        target = new Target("tenant", "store-1", command.id(), "11");
        assertThatThrownBy(() -> cancel(command, false)).isInstanceOf(BatonCommandGuard.Replay.class);
        var response = new BatonCommandGuard(jdbc, List.of(authority)).replay();
        assertThat(response.getStatusCode().value()).isEqualTo(204);
        assertThat(response.getHeaders().getFirst("Idempotency-Replayed")).isEqualTo("true");
        target = null;
        assertThatThrownBy(() -> cancel(command, false)).isInstanceOf(ResponseStatusException.class);
        assertThat(count("cancellations")).isOne();
        assertThat(count("modux_command_receipt")).isOne();
    }

    @Test
    void noApprovalOrChangedIntentNeverRuns() {
        assertThatThrownBy(() -> tx.executeWithoutResult(status ->
                new BatonCommandGuard(jdbc, List.of()).require(TEST_OPERATION, "v1", command))).isInstanceOf(ResponseStatusException.class);
        request("alice", KEY, null);
        assertThatThrownBy(() -> cancel(command, false)).isInstanceOf(ResponseStatusException.class);
        request("alice", null, RECEIPT);
        assertThatThrownBy(() -> cancel(command, false)).isInstanceOf(ResponseStatusException.class);
        request("bob", KEY, RECEIPT);
        assertThatThrownBy(() -> cancel(command, false)).isInstanceOf(ResponseStatusException.class);
        request("alice", UUID.randomUUID().toString(), RECEIPT);
        assertThatThrownBy(() -> cancel(command, false)).isInstanceOf(ResponseStatusException.class);
        request("alice", KEY, RECEIPT);
        assertThatThrownBy(() -> cancel(new Cancel(command.id(), 3), false)).isInstanceOf(ResponseStatusException.class);
        for (String value : List.of("tenant-2", "scope-2", "resource-2", "version-2")) {
            target = new Target(value.startsWith("tenant") ? value : "tenant", value.startsWith("scope") ? value : "store-1",
                    value.startsWith("resource") ? value : command.id(), value.startsWith("version") ? value : "10");
            assertThatThrownBy(() -> cancel(command, false)).isInstanceOf(ResponseStatusException.class);
        }
        target = approval.intent().target();
        approval = new Approval(approval.intent(), "reviewer", Instant.now().minusSeconds(1));
        assertThatThrownBy(() -> cancel(command, false)).isInstanceOf(ResponseStatusException.class);
        assertThat(count("modux_command_receipt")).isZero();
        assertThat(count("cancellations")).isZero();
    }

    @Test
    void twoWorkersShareOneExecution() throws Exception {
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var barrier = new java.util.concurrent.CyclicBarrier(2);
            java.util.concurrent.Callable<String> task = () -> {
                request("alice", KEY, RECEIPT);
                try {
                    barrier.await(10, java.util.concurrent.TimeUnit.SECONDS);
                    cancel(command, false);
                    return "applied";
                } catch (BatonCommandGuard.Replay replay) {
                    return "replayed";
                } finally {
                    clear();
                }
            };
            var first = pool.submit(task);
            var second = pool.submit(task);
            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder("applied", "replayed");
        }
        assertThat(count("cancellations")).isOne();
    }
}
