package io.mateu.modux.plugin;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.PortableBackend;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PortablePostgresTest {
    @TempDir Path temp;

    @Test void acceptsOneConcreteTenantAndRejectsAmbiguousDeployments() throws Exception {
        var palma = new PortableTestIdentity.Grant("sales", "place", "tenant:palma");
        var madrid = new PortableTestIdentity.Grant("sales", "place", "tenant:madrid");
        assertEquals("palma", PortableTestIdentity.create(List.of(palma)).database());
        var mixed = PortableTestIdentity.create(List.of(palma, madrid));
        assertThrows(IllegalArgumentException.class, mixed::database);
        try (var db = new PortablePostgres((args, env, input) -> {
            throw new AssertionError("Invalid database name reached Docker");
        })) {
            for (var name : List.of("template0", "template1", "", "a".repeat(64), "a b", "-test")) {
                assertThrows(IllegalArgumentException.class, () -> db.start(temp.resolve("durable.sql"), name));
            }
        }
    }

    @Test void onlyDurableServicesStageAndTrackTheSchema() throws Exception {
        var service = Files.createDirectory(temp.resolve("orders"));
        var profile = "python-fastapi";
        for (var file : PortableBackend.of(profile).files().values()) Files.writeString(service.resolve(file), file);
        var sql = service.resolve("durable.sql");
        try (var runtime = new PortableRuntime()) {
            assertThrows(IOException.class, () -> runtime.prepare(profile, service, true));
        }
        Files.writeString(sql, "SELECT 1;");
        try (var runtime = new PortableRuntime()) {
            runtime.prepare(profile, service, false);
            assertFalse(Files.exists(runtime.work.resolve("durable.sql")));
        }
        try (var runtime = new PortableRuntime()) {
            runtime.prepare(profile, service, true);
            assertEquals("SELECT 1;", Files.readString(runtime.work.resolve("durable.sql")));
            runtime.verifySources();
            Files.writeString(sql, "SELECT 2;");
            assertThrows(PortableRuntime.Failure.class, runtime::verifySources);
        }
    }

    @Test void durableModeRequiresMatchingManifestAndOpenApi() throws Exception {
        var json = new ObjectMapper();
        var protocol = json.createObjectNode().put("namespace", "mx_orders").put("contract", "a".repeat(64))
                .put("version", "1").put("saved", "Saved").put("requested", "Requested")
                .put("completed", "Completed").put("compensated", "Compensated");
        var operations = json.createArrayNode();
        operations.addObject().put("route", "/v1/place").set("durable", protocol);
        var paths = json.createObjectNode();
        var post = paths.putObject("/v1/place").putObject("post");
        var routes = Set.of("/v1/place");
        assertThrows(IllegalArgumentException.class,
                () -> PortableVerification.verifyDurability("orders", true, operations, paths, routes));
        post.set("x-modux-durable", protocol.deepCopy());
        PortableVerification.verifyDurability("orders", true, operations, paths, routes);
        assertThrows(IllegalArgumentException.class,
                () -> PortableVerification.verifyDurability("orders", false, operations, paths, routes));
        assertThrows(IllegalArgumentException.class,
                () -> PortableVerification.verifyDurability("other", true, operations, paths, routes));
        protocol.put("contract", "b".repeat(64));
        assertThrows(IllegalArgumentException.class,
                () -> PortableVerification.verifyDurability("orders", true, operations, paths, routes));
        protocol.remove("completed");
        post.set("x-modux-durable", protocol.deepCopy());
        assertThrows(IllegalArgumentException.class,
                () -> PortableVerification.verifyDurability("orders", true, operations, paths, routes));
    }

    @Test void onlyTheServiceReceivesFreshLoopbackCredentials() throws Exception {
        var sql = temp.resolve("durable.sql");
        var passwords = new java.util.HashSet<String>();
        for (int attempt = 0; attempt < 2; attempt++) {
            var commands = new ArrayList<List<String>>();
            try (var postgres = new PortablePostgres((args, env, input) -> {
                commands.add(args);
                if (args.getFirst().equals("create")) {
                    assertEquals(Set.of("POSTGRES_PASSWORD"), env.keySet());
                    passwords.add(env.get("POSTGRES_PASSWORD"));
                    assertTrue(args.containsAll(List.of("--pull=never", "127.0.0.1::5432", "postgres:17")));
                } else assertEquals(Map.of(), env);
                if (args.contains("psql")) {
                    assertTrue(args.containsAll(List.of("-1", "-X", "-v", "ON_ERROR_STOP=1", "-f", "-")));
                    assertEquals(sql, input);
                } else assertNull(input);
                return new PortablePostgres.Result(0, "127.0.0.1:49157\n");
            })) {
                var pg = postgres.start(sql);
                assertEquals("127.0.0.1", pg.get("PGHOST"));
                assertEquals("49157", pg.get("PGPORT"));
                assertTrue(passwords.contains(pg.get("PGPASSWORD")));
                assertFalse(commands.toString().contains(pg.get("PGPASSWORD")));
            }
            assertTrue(commands.stream().anyMatch(a -> a.contains("psql")));
            assertEquals(List.of("rm", "--force", "--volumes", commands.getFirst().get(3)), commands.getLast());
        }
        assertEquals(2, passwords.size());
    }

    @Test void startupAndSchemaFailuresDiscardDiagnosticsAndRemoveTheContainer() throws Exception {
        for (var fail : List.of("create", "start", "port", "psql")) {
            var commands = new ArrayList<List<String>>();
            var error = assertThrows(IOException.class, () -> {
                try (var postgres = new PortablePostgres((args, env, input) -> {
                    commands.add(args);
                    if (fail.equals("port")) return new PortablePostgres.Result(0, "0.0.0.0:5432");
                    if (args.contains(fail)) return new PortablePostgres.Result(1, "private diagnostic");
                    return new PortablePostgres.Result(0, "127.0.0.1:5432");
                })) {
                    postgres.start(temp.resolve("durable.sql"));
                }
            });
            assertFalse(error.getMessage().contains("private"));
            assertEquals("rm", commands.getLast().getFirst());
        }
    }
}
