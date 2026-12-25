package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The security defaults of a generated system with roles and no identity provider («Entradas»):
 * the use cases' REST border needs a signed-in caller unless the model declares the use case
 * public; the login's signing key and the scaffold users' passwords are the machine's (.env),
 * never known values. Generation only.
 */
@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SecureDefaultsGenerationTest {

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    Path out;

    @BeforeAll
    void generate() throws Exception {
        var store = Files.createTempDirectory("modux-secure-store");
        var source = HighLevelPatternsTest.STORE;
        try (Stream<Path> files = Files.walk(source)) {
            for (var f : files.toList()) {
                var target = store.resolve(source.relativize(f).toString());
                if (Files.isDirectory(f)) Files.createDirectories(target);
                else Files.copy(f, target);
            }
        }
        var useCase = store.resolve("useCases/uc-consultarPrecio.yaml");
        Files.writeString(useCase, Files.readString(useCase) + "publicAccess: true\nexposedAsGrpc: true\n");
        var guarded = store.resolve("useCases/uc-cerrarVenta.yaml");
        Files.writeString(guarded, Files.readString(guarded) + "exposedAsGrpc: true\n");
        // consumers of the bus besides subscriptions: an email notification and a projection, each on
        // an event of the system and on one from outside it (an external system's, emitted by no module)
        Files.writeString(store.resolve("domainEvents/ev-tarifa-externa.yaml"), """
                ---
                id: "ev-tarifa-externa"
                name: "TarifaExterna"
                modelId: "m-compra-realizada"
                projectId: "entradas"
                """);
        Files.writeString(store.resolve("notifications/ntf-tarifa.yaml"), """
                ---
                id: "ntf-tarifa"
                name: "AvisoDeTarifa"
                ownerBoundedContextId: "bc-ventas"
                eventId: "ev-tarifa-externa"
                channels:
                - "EMAIL"
                recipientRoleIds:
                - "role-promotora"
                subject: "Tarifa {compraId}"
                body: "<p>Nueva tarifa</p>"
                projectId: "entradas"
                """);
        Files.writeString(store.resolve("projections/proj-tarifas.yaml"), """
                ---
                id: "proj-tarifas"
                name: "Tarifas"
                handlers:
                - id: "h-tarifas-compra"
                  name: "onCompraRealizada"
                  domainEventId: "ev-compra-realizada"
                  type: "Upsert"
                - id: "h-tarifas-externa"
                  name: "onTarifaExterna"
                  domainEventId: "ev-tarifa-externa"
                  type: "Upsert"
                projectId: "entradas"
                """);
        var ventas = store.resolve("boundedContexts/bc-ventas.yaml");
        Files.writeString(ventas, Files.readString(ventas).replace("- \"proj-conciertos\"\n", "- \"proj-conciertos\"\n- \"proj-tarifas\"\n"));
        repository.loadFrom(store.toString());
        out = Files.createTempDirectory("modux-secure");
        generateCodeUseCase.handle(new GenerateCodeCommand("entradas", out.toString(), null, false));
    }

    @AfterAll
    void restore() {
        repository.loadFrom(HighLevelPatternsTest.STORE.toString());
    }

    private static String flat(Path file) throws Exception {
        return Files.readString(file).replaceAll("\\s+", " ").replace("( ", "(").replace(" )", ")")
                .replace(". ", ".").replace(" .", ".");
    }

    private Path securityConfigOf(String service) {
        return out.resolve(service + "/" + service + "-app/src/main/java/es/entradas/infra/in/security/SecurityConfig.java");
    }

    @Test
    void the_rest_border_needs_a_signed_in_caller() throws Exception {
        for (var service : new String[]{"ventas", "catalogo"}) {
            var security = flat(securityConfigOf(service));
            assertFalse(security.contains("\"/v1/**\", \"/error\""), security);
            assertFalse(security.matches(".*requestMatchers\\([^)]*\"/v1/\\*\\*\"[^)]*\\)\\.permitAll.*"), security);
            // the machine border: Mateu, MCP, the use cases' REST and the operations of the drawn APIs
            assertTrue(security.contains(".securityMatcher(\"/mateu/**\", \"/*/mateu/**\", \"/mcp\", \"/mcp/**\""), security);
            assertTrue(security.matches("(?s).*\\.securityMatcher\\([^)]*\"/v1/\\*\\*\"\\).*"), security);
            assertTrue(security.contains(".anyRequest().authenticated())"), security);
        }
    }

    @Test
    void only_a_use_case_declared_public_answers_without_signing_in() throws Exception {
        var catalogo = flat(securityConfigOf("catalogo"));
        assertTrue(catalogo.contains(".requestMatchers(org.springframework.http.HttpMethod.POST, \"/v1/consultarprecio\").permitAll()"), catalogo);
        var controller = Files.walk(out.resolve("catalogo")).filter(p -> p.getFileName().toString().equals("ConsultarPrecioController.java"))
                .findFirst().orElseThrow();
        assertTrue(Files.readString(controller).contains("@RequestMapping(\"/v1/consultarprecio\")"), "the permitted path is the controller's");
        var ventas = flat(securityConfigOf("ventas"));
        assertFalse(ventas.contains("permitAll()") && ventas.contains("HttpMethod."), ventas);
    }

    @Test
    void the_login_key_is_required_outside_the_local_profile() throws Exception {
        var cookie = Files.readString(out.resolve("ventas/ventas-app/src/main/java/es/entradas/infra/in/security/ModuxAuthCookie.java"));
        assertFalse(cookie.contains("getProperty(\"MODUX_AUTH_SECRET\", DEV_SECRET)"), cookie);
        assertTrue(cookie.contains("MODUX_AUTH_SECRET is not set (or is the development key)"), cookie);
        assertTrue(cookie.contains("Profiles.of(\"local\")") && cookie.contains("KUBERNETES_SERVICE_HOST"), cookie);
        var compose = Files.readString(out.resolve("docker-compose.yml"));
        assertTrue(compose.contains("MODUX_AUTH_SECRET: ${MODUX_AUTH_SECRET:?"), compose);
        assertFalse(compose.contains("sistema-local"), compose);
        assertFalse(compose.contains("EC_ADMIN_PASSWORD:-admin"), compose);
        for (var manifest : Files.list(out.resolve("deploy/k8s")).toList()) {
            var yaml = Files.readString(manifest);
            assertFalse(yaml.contains("key: auth, optional: true"), yaml);
            assertTrue(yaml.contains("{secretKeyRef: {name: entradas-db, key: auth}}"), yaml);
        }
        var k8s = Files.readString(out.resolve("ventas/k8s/ventas.yaml"));
        assertTrue(k8s.contains("name: MODUX_AUTH_SECRET") && k8s.contains("name: modux-auth"), k8s);
        assertTrue(Files.readString(out.resolve("up.sh")).contains(". ./.env"));
    }

    @Test
    void the_machines_secrets_are_random_written_once_and_kept() throws Exception {
        var env = Files.readString(out.resolve(".env"));
        assertTrue(env.matches("(?s).*MODUX_AUTH_SECRET=[0-9a-f]{64}\\n.*"), env);
        assertTrue(env.contains("MODUX_USER_CLIENTE_PASSWORD="), env);
        assertTrue(Files.readString(out.resolve(".gitignore")).contains(".env"));
        generateCodeUseCase.handle(new GenerateCodeCommand("entradas", out.toString(), null, false));
        assertEquals(env, Files.readString(out.resolve(".env")), "a second generation keeps the secrets");
    }

    @Test
    void scaffold_users_have_no_known_password_and_sign_ins_are_throttled() throws Exception {
        var security = Files.readString(securityConfigOf("ventas"));
        assertFalse(security.contains("{noop}cliente"), security);
        assertTrue(security.contains("ScaffoldUsers.add(users, env, \"cliente\", \"CLIENTE\")"), security);
        assertTrue(security.contains("new LoginThrottle(env)"), security);
        var users = Files.readString(out.resolve("ventas/ventas-app/src/main/java/es/entradas/infra/in/security/ScaffoldUsers.java"));
        assertTrue(users.contains("\"MODUX_USER_\" + role + \"_PASSWORD\""), users);
        assertTrue(users.contains("ModuxAuthCookie.developmentMode(env)"), users);
        var shell = Files.readString(out.resolve("entradas/src/main/java/es/entradas/entradas/infra/config/SecurityConfig.java"));
        assertFalse(shell.contains("{noop}"), shell);
        assertTrue(Files.exists(out.resolve("entradas/src/main/java/es/entradas/entradas/infra/config/LoginThrottle.java")));
    }

    @Test
    void the_grpc_border_follows_the_rest_borders_rules() throws Exception {
        var interceptor = Files.readString(out.resolve("catalogo/catalogo-app/src/main/java/es/entradas/infra/in/security/GrpcSecurityInterceptor.java"));
        assertTrue(interceptor.contains("@GlobalServerInterceptor"), interceptor);
        assertTrue(interceptor.contains("\"es.entradas.catalogo.CatalogoService/ConsultarPrecio\"")
                || interceptor.matches("(?s).*PUBLIC_METHODS =\\s*Set.of\\(\\s*\"[a-z.]+\\.[A-Za-z]+/ConsultarPrecio\"\\).*"), interceptor);
        assertFalse(interceptor.contains("/CerrarVenta\""), "a use case not declared public needs a caller: " + interceptor);
        assertTrue(interceptor.contains("Status.UNAUTHENTICATED"), interceptor);
        var endpoint = Files.walk(out.resolve("catalogo")).filter(p -> p.getFileName().toString().endsWith("GrpcEndpoint.java"))
                .findFirst().orElseThrow();
        assertTrue(Files.readString(endpoint).contains("Status.PERMISSION_DENIED"));
    }

    @Autowired
    io.mateu.modux.modeldrivengenerator.application.usecases.model.lint.ModelLintService lint;

    @Test
    void a_model_without_roles_or_idp_is_warned_about_and_logs_it() throws Exception {
        assertFalse(lint.lint().stream().anyMatch(f -> f.ruleId().equals("no-authorization-declared")), "entradas has roles");
        try {
            repository.loadFrom(Path.of("src/test/resources/examples/api-only-store.yaml").toAbsolutePath().toString());
            assertTrue(lint.lint().stream().anyMatch(f -> f.ruleId().equals("no-authorization-declared")
                    && f.message().contains("every endpoint is public")));
            var open = Files.createTempDirectory("modux-open");
            generateCodeUseCase.handle(new GenerateCodeCommand("biblioteca", open.toString(), null, true));
            var security = Files.walk(open).filter(p -> p.getFileName().toString().equals("SecurityConfig.java")).findFirst().orElseThrow();
            assertTrue(Files.readString(security).contains("No authorization declared in the model: every endpoint is public"));
        } finally {
            generate();
        }
    }

    private String generated(String name) throws Exception {
        try (Stream<Path> files = Files.walk(out)) {
            return Files.readString(files.filter(p -> p.getFileName().toString().equals(name)).findFirst().orElseThrow());
        }
    }

    @Test
    void an_email_notification_runs_only_signed_events_of_the_system() throws Exception {
        var internal = generated("AvisoDeCompraNotification.java");
        assertTrue(internal.contains("identities.verify(message) == null"), internal);
        assertTrue(internal.contains("refused a message without a valid identity"), internal);
        assertTrue(internal.contains("throw new org.springframework.messaging.MessagingException"), internal);
        assertFalse(internal.contains("unsigned event from an external source"), internal);
        var external = generated("AvisoDeTarifaNotification.java");
        assertTrue(external.contains("unsigned event from an external source"), external);
        assertFalse(external.contains("throw new org.springframework.messaging.MessagingException"), external);
    }

    @Test
    void a_projection_runs_only_signed_events_of_the_system() throws Exception {
        var projection = flat(Files.walk(out).filter(p -> p.getFileName().toString().equals("Tarifas.java")
                || p.getFileName().toString().equals("TarifasProjection.java")).findFirst().orElseThrow());
        var internal = projection.substring(projection.indexOf("OnCompraRealizada()"), projection.indexOf("OnTarifaExterna()"));
        var external = projection.substring(projection.indexOf("OnTarifaExterna()"));
        assertTrue(internal.contains("refused a message without a valid identity"), internal);
        assertTrue(internal.contains("throw new org.springframework.messaging.MessagingException"), internal);
        assertTrue(external.contains("unsigned event from an external source"), external);
        assertFalse(external.contains("refused a message without a valid identity"), external);
    }

    @Test
    void a_message_signature_is_bound_to_its_topic_its_id_and_its_age() throws Exception {
        var interceptor = flat(Files.walk(out).filter(p -> p.getFileName().toString().equals("BusIdentityInterceptor.java")).findFirst().orElseThrow());
        assertTrue(interceptor.contains("record.topic(), java.util.UUID.randomUUID().toString(), System.currentTimeMillis())"), interceptor);
        var identity = generated("MessageIdentity.java");
        assertTrue(identity.contains("parts.length != 6"), identity);
        assertTrue(identity.contains("!parts[3].equals(topic.toString())"), identity);
        assertTrue(identity.contains("env.getProperty(\"MODUX_BUS_MAX_AGE\", \"P7D\")"), identity);
        assertTrue(identity.contains("signedAt > now + CLOCK_SKEW.toMillis()"), identity);
    }

    @Test
    void a_browser_page_of_another_site_cannot_act_with_the_systems_credentials() throws Exception {
        java.util.List<Path> guards;
        try (Stream<Path> files = Files.walk(out)) {
            guards = files.filter(p -> p.getFileName().toString().equals("CrossSiteRequestGuard.java")).toList();
        }
        assertTrue(guards.stream().anyMatch(p -> p.toString().contains("/gateway/")), guards.toString());
        assertTrue(guards.stream().anyMatch(p -> p.toString().contains("/catalogo/catalogo-app/")), guards.toString());
        assertTrue(guards.stream().anyMatch(p -> p.toString().contains("/infra/config/")), "the shell's: " + guards);
        var gateway = Files.readString(guards.stream().filter(p -> p.toString().contains("/gateway/")).findFirst().orElseThrow());
        assertTrue(gateway.contains("@org.springframework.stereotype.Component"), gateway);
        var guard = flat(guards.get(0));
        assertTrue(guard.contains("request.getHeader(\"Sec-Fetch-Site\")"), guard);
        assertTrue(guard.contains("env.getProperty(\"MODUX_TRUSTED_ORIGINS\", \"\")"), guard);
        assertTrue(guard.contains("SAFE_METHODS = Set.of(\"GET\", \"HEAD\", \"OPTIONS\", \"TRACE\")"), guard);
        var security = flat(securityConfigOf("catalogo"));
        assertTrue(security.contains("public CrossSiteRequestGuard crossSiteRequestGuard()"), security);
    }

    @Test
    void the_sign_in_throttle_counts_the_login_path_however_it_is_spelled() throws Exception {
        var throttle = Files.readString(Files.walk(out).filter(p -> p.getFileName().toString().equals("LoginThrottle.java")).findFirst().orElseThrow());
        assertTrue(throttle.contains("isLoginPath(request.getRequestURI())"), throttle);
        assertTrue(throttle.contains("URLDecoder.decode"), throttle);
        assertFalse(throttle.contains("getRequestURI().endsWith(\"/login\")"), throttle);
    }

    @Test
    void every_sign_in_is_counted_by_the_client_the_gateway_signed_and_from_spring_securitys_own_events() throws Exception {
        var throttle = flat(Files.walk(out).filter(p -> p.toString().contains("/catalogo-app/") && p.getFileName().toString().equals("LoginThrottle.java")).findFirst().orElseThrow());
        assertTrue(throttle.contains("public void onApplicationEvent(AbstractAuthenticationEvent event)"), throttle);
        // unreadable Basic credentials are counted, never let through uncounted
        assertTrue(throttle.contains("if (username == null && hasBasic(request))"), throttle);
        // the client is the gateway's signed X-Modux-Client, else the connection: X-Forwarded-For is not believed
        assertTrue(throttle.contains("CLIENT_HEADER = \"X-Modux-Client\""), throttle);
        assertFalse(throttle.contains("request.getHeader(\"X-Forwarded-For\")"), throttle);
        var gateway = Files.readString(out.resolve("gateway/src/main/java/es/entradas/gateway/ClientAddress.java"));
        assertTrue(gateway.contains("MODUX_TRUSTED_PROXY_HOPS"), gateway);
        // gRPC's Basic metadata goes through the same throttle
        var grpc = flat(Files.walk(out).filter(p -> p.getFileName().toString().equals("GrpcSecurityInterceptor.java")).findFirst().orElseThrow());
        assertTrue(grpc.contains("throttle.refuses(") && grpc.contains("throttle.failed(") && grpc.contains("Status.RESOURCE_EXHAUSTED"), grpc);
        var security = flat(securityConfigOf("catalogo"));
        assertTrue(security.contains("return new LoginThrottle(env);"), security);
    }

    @Test
    void the_proxy_cache_keys_by_the_scope_header_the_model_names() throws Exception {
        var cache = Files.walk(out).filter(p -> p.getFileName().toString().equals("ProxyCacheFilter.java")).findFirst();
        assertTrue(cache.isPresent(), "entradas caches a proxy");
        // entradas declares no scope: the default header name
        assertTrue(Files.readString(cache.get()).contains("request.getHeader(\"X-Scope\")"));
    }

    @Test
    void the_idp_catalogue_is_behind_the_systems_login() throws Exception {
        var security = Files.readString(out.resolve("idp-catalog/src/main/java/es/entradas/catalog/infra/config/CatalogSecurityConfig.java"));
        assertTrue(security.contains(".anyRequest().authenticated())"), security);
        assertTrue(security.contains(".addFilterBefore(authCookie, BasicAuthenticationFilter.class)"), security);
        assertTrue(Files.exists(out.resolve("idp-catalog/src/main/java/es/entradas/catalog/infra/config/ModuxAuthCookie.java")));
        assertTrue(Files.readString(out.resolve("idp-catalog/pom.xml")).contains("spring-boot-starter-security"));
        // behind the gateway the redirect to the login names the gateway's host, not the container's
        assertTrue(Files.readString(out.resolve("idp-catalog/src/main/resources/application.yaml")).contains("use-relative-redirects: true"));
        var compose = Files.readString(out.resolve("docker-compose.yml"));
        var catalogue = compose.substring(compose.indexOf("  idp-catalog:"));
        catalogue = catalogue.substring(0, catalogue.indexOf("\n\n") > 0 ? catalogue.indexOf("\n\n") : catalogue.length());
        assertTrue(catalogue.contains("MODUX_AUTH_SECRET"), catalogue);
    }

    @Test
    void on_kubernetes_the_scaffold_users_take_their_passwords_from_the_namespaces_secret() throws Exception {
        var manifest = Files.readString(out.resolve("deploy/k8s/prod.yaml"));
        assertTrue(manifest.contains("- name: MODUX_USER_PROMOTORA_PASSWORD"), manifest);
        assertTrue(manifest.contains("key: modux-user-promotora-password"), manifest);
        var targets = Files.readString(out.resolve("deploy/targets.json"));
        assertTrue(targets.contains("modux-user-promotora-password"), "modux:deploy makes it up: " + targets);
    }
}
