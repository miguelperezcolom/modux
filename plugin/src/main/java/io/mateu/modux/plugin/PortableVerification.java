package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generateaf.ScenarioOutcome;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.ServiceEntity;
import org.apache.maven.plugin.logging.Log;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Evidence belongs to this invocation, never to a previous binary or to a different service. */
final class PortableVerification {
    private PortableVerification() {}

    private record Plan(String slug, String profile, boolean durable, List<PortableScenarios.Check> checks) {}

    static Map<String, ScenarioOutcome> verify(EvolutionReport report, ModuxModel model, List<ServiceEntity> services,
                                               Path output, boolean critical, boolean offline, Log log) throws Exception {
        List<Plan> plans;
        try {
            plans = plan(model, services, output, critical);
        } catch (IOException unreadable) {
            report.block("Cannot read the generated portable manifests or OpenAPI documents. Regenerate and retry.");
            return Map.of();
        } catch (IllegalArgumentException incomplete) {
            report.block(incomplete.getMessage());
            return Map.of();
        }
        var outcomes = new LinkedHashMap<String, ScenarioOutcome>();
        int passed = 0, rejected = 0, protectedScenarios = 0;
        var failures = new ArrayList<String>();
        var snapshots = new ArrayList<PortableRuntime>();
        for (var plan : plans) {
            var service = plan.slug() + " (" + plan.profile() + ")";
            log.info("Modux: verifying " + service);
            var probed = new HashSet<String>();
            var grants = plan.checks().stream().map(PortableScenarios.Check::grant)
                    .filter(java.util.Objects::nonNull).distinct().toList();
            var identity = grants.isEmpty() ? null : PortableTestIdentity.create(grants);
            try (var runtime = PortableRuntime.start(plan.profile(), output.resolve(plan.slug()), offline, identity, plan.durable())) {
                snapshots.add(runtime);
                for (var check : plan.checks()) {
                    if (!runtime.alive()) throw new IOException("Service stopped");
                    try {
                        check.run(runtime.baseUri(), identity);
                        if (check.grant() != null) protectedScenarios++;
                        if (critical && probed.add(check.route())) {
                            check.rejectInvalid(runtime.baseUri(), identity);
                            rejected++;
                        }
                        if (!runtime.alive()) throw new IOException("Service stopped");
                        outcomes.putIfAbsent(check.key(), ScenarioOutcome.PASSES);
                        passed++;
                    } catch (PortableScenarios.Failure wrong) {
                        outcomes.put(check.key(), ScenarioOutcome.FAILS);
                        failures.add(service + " " + check.key() + ": " + wrong.getMessage());
                    }
                }
            } catch (InterruptedException interrupted) {
                throw interrupted;
            } catch (PortableRuntime.Failure failure) {
                failures.add(service + ": " + failure.getMessage());
            } catch (Exception failure) {
                // Tool output can contain private payloads. Do not copy it to the report.
                failures.add(service + ": could not build, start or finish the service. Check the runtime and dependencies.");
            }
        }
        // The first service may have been edited while the last one was compiling.
        for (var snapshot : snapshots) {
            try {
                snapshot.verifySources();
            } catch (IOException changed) {
                failures.add("Could not confirm unchanged portable sources. Run again.");
                break;
            }
        }
        if (!failures.isEmpty()) {
            failures.forEach(log::error);
            report.fail(String.join("; ", failures));
            // A second deployment of the same operation may have failed before answering.
            outcomes.values().removeIf(value -> value == ScenarioOutcome.PASSES);
        } else {
            report.pass("Passing HTTP scenarios: " + passed + ", invalid requests rejected: " + rejected
                    + ", synthetic protected scenarios: " + protectedScenarios + ", services: " + plans.stream().map(p -> p.slug() + " (" + p.profile() + ")").toList());
        }
        return outcomes;
    }

    /** Validate the entire plan before starting any project code. */
    private static List<Plan> plan(ModuxModel model, List<ServiceEntity> services, Path output,
                                   boolean critical) throws IOException {
        var plans = new ArrayList<Plan>();
        var json = new ObjectMapper()
                .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        var remaining = new HashSet<String>();
        try (var children = Files.list(output)) {
            children.filter(dir -> Files.isRegularFile(dir.resolve(".modux/portable.json"))
                    || Files.isDirectory(dir.resolve(dir.getFileName() + "-custom")))
                    .forEach(dir -> remaining.add(dir.getFileName().toString()));
        }
        var covered = new HashSet<String>();
        for (var service : services) {
            var slug = GenerateCodeUseCase.serviceName(service);
            var root = output.resolve(slug);
            if (!remaining.remove(slug) || service.targetProfile() == null)
                throw new IllegalArgumentException("Expected a distinct generated directory per portable service");
            var manifest = json.readTree(root.resolve(".modux/portable.json").toFile());
            if (!slug.equals(manifest.path("slug").asText())
                    || !service.targetProfile().equals(manifest.path("profile").asText()))
                throw new IllegalArgumentException("Generated runtime does not match the model");
            var checks = PortableScenarios.plan(model, service);
            var paths = json.readTree(root.resolve("openapi.json").toFile()).path("paths");
            var routes = checks.stream().map(PortableScenarios.Check::route).collect(Collectors.toSet());
            if (paths.size() != routes.size() || routes.stream().anyMatch(r -> !paths.path(r).path("post").isObject()))
                throw new IllegalArgumentException("Scenarios must cover every generated portable POST route");
            checks.forEach(c -> covered.add(c.key()));
            boolean durable = "postgresql".equalsIgnoreCase(service.database()) && service.outboxEnabled();
            verifyDurability(slug, durable, manifest.path("ops"), paths, routes);
            plans.add(new Plan(slug, service.targetProfile(), durable, checks));
        }
        if (!remaining.isEmpty() || plans.isEmpty())
            throw new IllegalArgumentException("Generated service directories do not match this model");
        for (var operation : model.data().useCases()) {
            var examples = operation.scenarios();
            if (examples == null || examples.isEmpty()) {
                if (critical) throw new IllegalArgumentException("CRITICAL requires scenarios for every use case");
            } else if (examples.stream().anyMatch(s -> !covered.contains(operation.id() + "/" + s.id()))) {
                throw new IllegalArgumentException("Some scenarios have no portable service");
            }
        }
        for (var context : model.data().boundedContexts()) {
            if (context.bddScenarios() != null && !context.bddScenarios().isEmpty())
                throw new IllegalArgumentException("Cannot execute context BDD on a portable runtime");
        }
        return plans;
    }

    static void verifyDurability(String slug, boolean durable, JsonNode operations, JsonNode paths,
                                 Set<String> routes) {
        if (!durable) {
            for (var op : operations) {
                if (op.has("durable")) throw new IllegalArgumentException("Unexpected durable manifest");
            }
            if (routes.stream().anyMatch(route -> paths.path(route).path("post").has("x-modux-durable")))
                throw new IllegalArgumentException("Unexpected durable OpenAPI operation");
            return;
        }
        if (routes.size() != 1 || !operations.isArray() || operations.size() != 1)
            throw new IllegalArgumentException("Expected one durable operation");
        var op = operations.get(0);
        var route = routes.iterator().next();
        var protocol = op.path("durable");
        if (!route.equals(op.path("route").textValue()) || !protocol.isObject()
                || !("mx_" + slug.replace('-', '_')).equals(protocol.path("namespace").textValue())
                || !protocol.path("contract").isTextual() || !protocol.path("contract").asText().matches("[0-9a-f]{64}")
                || !protocol.path("version").isTextual() || !protocol.path("version").asText().matches("[1-9][0-9]{0,9}")
                || Long.parseLong(protocol.path("version").asText()) > Integer.MAX_VALUE
                || !protocol.equals(paths.path(route).path("post").path("x-modux-durable")))
            throw new IllegalArgumentException("Durable manifest and OpenAPI must agree with the service");
        var events = new HashSet<String>();
        for (var event : List.of("saved", "requested", "completed", "compensated")) {
            var name = protocol.path(event).textValue();
            if (name == null || !name.matches("[A-Z][A-Za-z0-9]*") || !events.add(name))
                throw new IllegalArgumentException("Expected four distinct durable events");
        }
    }
}
