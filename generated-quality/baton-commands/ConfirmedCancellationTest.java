package com.example.tickets;

import com.example.tickets.application.Forbidden;
import com.example.tickets.infra.in.rest.BusinessRuleExceptionHandler;
import com.example.tickets.orders.application.out.BatonCommands;
import com.example.tickets.orders.application.out.BatonCommands.*;
import com.example.tickets.orders.application.usecases.canceltickets.*;
import com.example.tickets.orders.infra.in.rest.BatonCommandGuard;
import com.example.tickets.orders.infra.in.rest.CancelTicketsController;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ConfirmedCancellationTest {
    private static final String KEY = UUID.randomUUID().toString();
    private static final String RECEIPT = UUID.randomUUID().toString();
    private static final String URL = "/v1/tickets/cancel";
    private static final String BODY = "{\"orderId\":\"ticket-7\",\"quantity\":2}";

    private static JwtAuthenticationToken actor(String role) {
        var jwt = Jwt.withTokenValue("fixture").header("alg", "RS256").claim("iss", "https://issuer.example")
                .subject("alice").expiresAt(Instant.now().plusSeconds(120)).build();
        return new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }

    @Configuration
    @EnableTransactionManagement
    @EnableMethodSecurity
    @Import({CancelTicketsController.class, CancelTicketsUseCase.class, Forbidden.class, BatonCommandGuard.class})
    static class Config {
        @Bean JdbcTemplate jdbc() {
            var jdbc = new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID()
                    + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1"));
            new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
                    new org.springframework.core.io.ClassPathResource("db/migration/V1__baseline.sql")).execute(jdbc.getDataSource());
            jdbc.execute("create table bookings (id varchar primary key, seats integer, version integer)");
            jdbc.update("insert into bookings values ('ticket-7', 8, 1)");
            return jdbc;
        }
        @Bean DataSourceTransactionManager transactions(JdbcTemplate jdbc) {
            return new DataSourceTransactionManager(jdbc.getDataSource());
        }
        @Bean CancelTicketsSteps steps(JdbcTemplate jdbc) {
            return command -> jdbc.update("update bookings set seats = seats - ?, version = version + 1 where id = ?",
                    command.quantity(), command.orderId());
        }
        @Bean ConfirmationAuthority approvals(JdbcTemplate jdbc) {
            var intent = BatonCommands.intent(actor("STAFF"), "cancel", "v1", new CancelTicketsCommand("ticket-7", 2),
                    new Target("tenant", "venue", "ticket-7", "1"), KEY);
            var approved = new Approval(intent, "human", Instant.now().plusSeconds(60));
            return new ConfirmationAuthority() {
                public Target authorizeAndLock(JwtAuthenticationToken actor, String operation, Object body) {
                    var id = ((CancelTicketsCommand) body).orderId();
                    var version = jdbc.queryForObject("select version from bookings where id = ? for update", Integer.class, id);
                    return new Target("tenant", "venue", id, version.toString());
                }
                public Approval approved(String receipt) { return RECEIPT.equals(receipt) ? approved : null; }
            };
        }
    }

    @Test
    void directRestRequiresPermissionAndAnIndependentConfirmationEvenOnRetry() throws Exception {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var mvc = MockMvcBuilders.standaloneSetup(context.getBean(CancelTicketsController.class))
                    .setControllerAdvice(context.getBean(BatonCommandGuard.class), new BusinessRuleExceptionHandler()).build();
            var jdbc = context.getBean(JdbcTemplate.class);
            SecurityContextHolder.getContext().setAuthentication(actor("STAFF"));
            mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY)
                    .header("Idempotency-Key", KEY)).andExpect(status().isBadRequest());
            var request = post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY)
                    .header("Idempotency-Key", KEY).header("X-Modux-Confirmation", RECEIPT);
            mvc.perform(request).andExpect(status().isOk());
            mvc.perform(request).andExpect(status().isNoContent()).andExpect(header().string("Idempotency-Replayed", "true"));
            SecurityContextHolder.getContext().setAuthentication(actor("VIEWER"));
            mvc.perform(request).andExpect(status().isForbidden());
            assertThat(jdbc.queryForObject("select seats from bookings", Integer.class)).isEqualTo(6);
            assertThat(jdbc.queryForObject("select count(*) from modux_command_receipt", Integer.class)).isOne();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
