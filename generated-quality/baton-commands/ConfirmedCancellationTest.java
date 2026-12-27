package com.example.tickets;

import com.example.tickets.application.Forbidden;
import com.example.tickets.infra.in.rest.BusinessRuleExceptionHandler;
import com.example.tickets.orders.application.out.BatonCommands;
import com.example.tickets.orders.application.out.BatonCommands.*;
import com.example.tickets.orders.application.usecases.canceltickets.*;
import com.example.tickets.orders.infra.in.rest.BatonCommandGuard;
import com.example.tickets.orders.infra.in.rest.CancelTicketsController;
import com.example.tickets.orders.infra.in.rest.BatonReview;
import com.example.tickets.orders.infra.in.rest.CancelTicketsReviewController;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.DefaultCsrfToken;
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

    private static void signIn(String subject,String... roles) {
        var jwt=Jwt.withTokenValue("fixture").header("alg","RS256").claim("iss","https://issuer.example")
                .subject(subject).expiresAt(Instant.now().plusSeconds(120)).build();
        var grants=java.util.Arrays.stream(roles).map(r -> new SimpleGrantedAuthority("ROLE_"+r)).toList();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt,grants));
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named="review.mode",matches="independent")
    void onlyAnotherAuthorizedManagerCanDecide() throws Exception {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var mvc = MockMvcBuilders.standaloneSetup(context.getBean(CancelTicketsReviewController.class),
                            context.getBean(CancelTicketsController.class))
                    .setControllerAdvice(context.getBean(BatonCommandGuard.class), new BusinessRuleExceptionHandler()).build();
            var db=context.getBean(JdbcTemplate.class);
            var session=new MockHttpSession();
            var csrf=new DefaultCsrfToken("X-CSRF-TOKEN","_csrf","test");
            signIn("alice","STAFF","MANAGER");
            mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(BODY)
                    .header("Idempotency-Key",KEY).header("X-Modux-Confirmation",RECEIPT)).andExpect(status().isForbidden());
            var response=mvc.perform(post(URL+"/proposals").contentType(MediaType.APPLICATION_JSON).content(BODY))
                    .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
            var path=new com.fasterxml.jackson.databind.ObjectMapper().readTree(response).get("reviewPath").asText();
            var view=org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path)
                    .session(session).requestAttr(CsrfToken.class.getName(),csrf);
            mvc.perform(view).andExpect(status().isForbidden());
            signIn("bob","STAFF");
            mvc.perform(view).andExpect(status().isForbidden());
            signIn("outside","STAFF","MANAGER");
            mvc.perform(view).andExpect(status().isForbidden());
            signIn("claire","STAFF","MANAGER");
            mvc.perform(view).andExpect(status().isOk());
            var decision=post(path).session(session).param("decision","approve");
            signIn("claire","STAFF");
            mvc.perform(decision).andExpect(status().isForbidden());
            signIn("alice","STAFF","MANAGER");
            mvc.perform(decision).andExpect(status().isForbidden());
            assertThat(db.queryForObject("select seats from bookings",Integer.class)).isEqualTo(8);
            signIn("claire","STAFF","MANAGER");
            mvc.perform(decision).andExpect(status().isOk());
            mvc.perform(decision).andExpect(status().isGone());
            assertThat(db.queryForObject("select seats from bookings",Integer.class)).isEqualTo(6);
            assertThat(db.queryForObject("select count(*) from modux_command_review where requester_hash<>reviewer_hash"
                    +" and approval_role='MANAGER' and decided_at is not null and payload is null",Integer.class)).isOne();
        } finally { SecurityContextHolder.clearContext(); }
    }

    @Configuration
    @EnableTransactionManagement
    @EnableMethodSecurity
    @Import({CancelTicketsController.class, CancelTicketsUseCase.class, Forbidden.class, BatonCommandGuard.class, BatonReview.class, CancelTicketsReviewController.class,
            com.example.tickets.orders.application.usecases.droptickets.DropTicketsUseCase.class, com.example.tickets.orders.infra.in.rest.DropTicketsReviewController.class,
            com.example.tickets.orders.application.usecases.voidticket.VoidTicketUseCase.class, com.example.tickets.orders.infra.in.rest.VoidTicketReviewController.class})
    static class Config {
        @Bean jakarta.validation.Validator validator() {
            return jakarta.validation.Validation.buildDefaultValidatorFactory().getValidator();
        }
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
        @Bean com.example.tickets.orders.application.usecases.droptickets.DropTicketsSteps dropSteps() { return command -> {}; }
        @Bean com.example.tickets.orders.application.usecases.voidticket.VoidTicketSteps voidSteps() { return command -> {}; }
        @Bean ConfirmationAuthority approvals(JdbcTemplate jdbc) {
            var intent = BatonCommands.intent(actor("STAFF"), "cancel", "v1", new CancelTicketsCommand("ticket-7", 2),
                    new Target("tenant", "venue", "ticket-7", "1"), KEY);
            var approved = new Approval(intent, "human", Instant.now().plusSeconds(60));
            return new ConfirmationAuthority() {
                public Target authorizeAndLock(JwtAuthenticationToken actor, String operation, Object body) {
                    if (!(body instanceof CancelTicketsCommand cancel)) return new Target("tenant", "venue", "ticket-7", "1");
                    var id = cancel.orderId();
                    var version = jdbc.queryForObject("select version from bookings where id = ? for update", Integer.class, id);
                    return new Target("tenant", "venue", id, version.toString());
                }
                public String selfReview(JwtAuthenticationToken actor,String op,Object body,Target target) {
                    if (!(body instanceof CancelTicketsCommand c)) return "Another change of ticket-7";
                    return c.quantity()==2 ? "Cancel two seats <Palma>" : null;
                }
                public String independentReview(JwtAuthenticationToken actor,String op,Object body,Target target,Requester requester) {
                    if (!"alice".equals(requester.subject()) || "outside".equals(actor.getToken().getSubject())) return null;
                    return selfReview(actor,op,body,target);
                }
                public Approval approved(String receipt) { return RECEIPT.equals(receipt) ? approved : null; }
            };
        }
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named="review.mode",matches="self")
    void everyCommandHasItsOwnReviewRoute() throws Exception {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            // the three together: two routes alike would stop the service from starting
            var mvc = MockMvcBuilders.standaloneSetup(context.getBean(CancelTicketsReviewController.class),
                    context.getBean(com.example.tickets.orders.infra.in.rest.DropTicketsReviewController.class),
                    context.getBean(com.example.tickets.orders.infra.in.rest.VoidTicketReviewController.class)).build();
            SecurityContextHolder.getContext().setAuthentication(actor("STAFF"));
            var reviews = new java.util.HashSet<String>();
            for (String path : List.of("/v1/tickets/cancel/proposals", "/v1/tickets/cancel/proposals/delete", "/v1/tickets/{id}/void/proposals")) {
                var answer = new com.fasterxml.jackson.databind.ObjectMapper().readTree(mvc.perform(post(path, "7").contentType(MediaType.APPLICATION_JSON).content(BODY))
                        .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString());
                assertThat(answer.get("status").asText()).isEqualTo("PENDING_HUMAN_REVIEW");
                var review = answer.get("reviewPath").asText();
                assertThat(review).doesNotContain("{");
                reviews.add(review.substring(0, review.lastIndexOf('/')));
                mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(review).session(new MockHttpSession())
                        .requestAttr(CsrfToken.class.getName(), new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "test"))).andExpect(status().isOk());
            }
            assertThat(reviews).hasSize(3);
            assertThat(context.getBean(JdbcTemplate.class).queryForObject("select seats from bookings", Integer.class)).isEqualTo(8);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named="review.mode",matches="self")
    void reviewIsBoundToTheViewedVersionAndDecisionIsFinal() throws Exception {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var mvc = MockMvcBuilders.standaloneSetup(context.getBean(CancelTicketsReviewController.class)).build();
            var db = context.getBean(JdbcTemplate.class);
            var session = new MockHttpSession();
            SecurityContextHolder.getContext().setAuthentication(actor("STAFF"));
            var csrf = new DefaultCsrfToken("X-CSRF-TOKEN","_csrf","test");
            for (String action : List.of("reject","approve","stale","expire")) {
                var response = mvc.perform(post(URL + "/proposals").contentType(MediaType.APPLICATION_JSON).content(BODY))
                        .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
                var path = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response).get("reviewPath").asText();
                var decision = post(path).session(session).param("decision",action.equals("reject")?"reject":"approve");
                mvc.perform(decision).andExpect(status().isForbidden());
                mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path)
                        .session(session).requestAttr(CsrfToken.class.getName(),csrf)).andExpect(status().isOk())
                        .andExpect(content().string(org.hamcrest.Matchers.containsString("Cancel two seats &lt;Palma&gt;")));
                if (action.equals("stale")) {
                    db.update("update bookings set version=version+1");
                    mvc.perform(decision).andExpect(status().isForbidden());
                } else if (action.equals("expire")) {
                    db.update("update modux_command_review set expires_at=current_timestamp");
                    context.getBean(BatonReview.class).expire();
                    mvc.perform(decision).andExpect(status().isGone());
                } else {
                    mvc.perform(decision).andExpect(status().isOk());
                    mvc.perform(decision).andExpect(status().isGone());
                    assertThat(db.queryForObject("select seats from bookings",Integer.class))
                            .isEqualTo(action.equals("reject")?8:6);
                }
            }
            assertThat(db.queryForObject("select count(*) from modux_command_review where payload is not null",Integer.class)).isZero();
            assertThat(db.queryForObject("select count(*) from modux_command_receipt",Integer.class)).isOne();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named="review.mode",matches="self")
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

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder proposal(String body, String... keys) {
        var request = post(URL + "/proposals").contentType(MediaType.APPLICATION_JSON).content(body);
        for (String key : keys) request.header("Idempotency-Key", key);
        return request;
    }

    private static String reviewOf(org.springframework.test.web.servlet.MockMvc mvc, String... keys) throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper().readTree(mvc.perform(proposal(BODY, keys))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString()).get("reviewPath").asText();
    }

    @Test
    void aRepeatedProposalKeepsOneReviewAndNeverReopensADecision() throws Exception {
        boolean independent = "independent".equals(System.getProperty("review.mode"));
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var mvc = MockMvcBuilders.standaloneSetup(context.getBean(CancelTicketsReviewController.class))
                    .setControllerAdvice(new BusinessRuleExceptionHandler()).build();
            var db = context.getBean(JdbcTemplate.class);
            for (String[] keys : new String[][]{{}, {KEY}}) {
                signIn("alice", "STAFF");
                // two copies at once, and another after a lost answer
                var start = new java.util.concurrent.CountDownLatch(1);
                try (var both = java.util.concurrent.Executors.newFixedThreadPool(2)) {
                    var copy = (java.util.concurrent.Callable<String>) () -> {
                        signIn("alice", "STAFF");
                        start.await();
                        try { return reviewOf(mvc, keys); } finally { SecurityContextHolder.clearContext(); }
                    };
                    var first = both.submit(copy);
                    var second = both.submit(copy);
                    start.countDown();
                    assertThat(first.get()).isEqualTo(second.get());
                }
                var expires = db.queryForObject("select expires_at from modux_command_review where decision='pending'", java.sql.Timestamp.class);
                var path = reviewOf(mvc, keys);
                assertThat(db.queryForObject("select expires_at from modux_command_review where decision='pending'", java.sql.Timestamp.class))
                        .isEqualTo(expires);

                if (keys.length == 1) {
                    mvc.perform(proposal("{\"orderId\":\"ticket-7\",\"quantity\":3}", keys)).andExpect(status().isForbidden());
                    db.update("update bookings set version=version+1");
                    mvc.perform(proposal(BODY, keys)).andExpect(status().isConflict());
                    db.update("update bookings set version=version-1");
                    mvc.perform(proposal(BODY, "short")).andExpect(status().isBadRequest());
                    mvc.perform(proposal(BODY, KEY, KEY)).andExpect(status().isBadRequest());
                }
                signIn("alice", "VIEWER");
                org.assertj.core.api.Assertions.assertThatThrownBy(() -> mvc.perform(proposal(BODY, keys)))
                        .hasRootCauseInstanceOf(org.springframework.security.access.AccessDeniedException.class);

                var session = new MockHttpSession();
                signIn(independent ? "claire" : "alice", "STAFF", "MANAGER");
                mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path).session(session)
                        .requestAttr(CsrfToken.class.getName(), new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "test"))).andExpect(status().isOk());
                mvc.perform(post(path).session(session).param("decision", "reject")).andExpect(status().isOk());
                signIn("alice", "STAFF");
                if (keys.length == 1) mvc.perform(proposal(BODY, keys)).andExpect(status().isGone());
                else assertThat(reviewOf(mvc)).isNotEqualTo(path);
                db.update("update modux_command_review set expires_at=current_timestamp where decision='pending'");
                context.getBean(BatonReview.class).expire();
            }
            // an expired one is not extended: without a key it is a new request, with one the key is spent
            var unused = UUID.randomUUID().toString();
            var expired = reviewOf(mvc, unused);
            db.update("update modux_command_review set expires_at=current_timestamp where decision='pending'");
            mvc.perform(proposal(BODY, unused)).andExpect(status().isGone());
            assertThat(reviewOf(mvc)).isNotEqualTo(expired);
            // a key belongs to one person
            if (!independent) {
                var mine = reviewOf(mvc, "shared-key-0123456789");
                signIn("bob", "STAFF");
                assertThat(reviewOf(mvc, "shared-key-0123456789")).isNotEqualTo(mine);
            }
            assertThat(db.queryForObject("select seats from bookings", Integer.class)).isEqualTo(8);
        } finally { SecurityContextHolder.clearContext(); }
    }
}
