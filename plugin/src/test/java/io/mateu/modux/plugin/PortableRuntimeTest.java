package io.mateu.modux.plugin;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.PortableBackend;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PortableRuntimeTest {
    @TempDir Path temp;

    @Test void buildsFromGeneratedSourcesAndActiveCustomTreeOnly() throws Exception {
        for (var profile : List.of("java-quarkus", "java-micronaut", "csharp-aspnetcore", "rust-axum",
                "python-fastapi", "typescript-fastify")) {
            var service = temp.resolve(profile).resolve("demo");
            var backend = PortableBackend.of(profile);
            var active = backend.hook("demo", profile, "Greet");
            for (var path : backend.files().values()) file(service, path);
            file(service, active);
            file(service, backend.accessFile());
            file(service, "demo-custom/old/Greet.java");
            file(service, ".modux/proposals/" + profile + "/Greet.txt");
            file(service, "target/service.jar");
            file(service, "dist/main.js");
            file(service, "node_modules/typescript/bin/tsc");
            file(service, "package-lock.json");
            file(service, "Cargo.lock");

            try (var runtime = new PortableRuntime()) {
                runtime.prepare(profile, service);
                var work = runtime.work;
                assertEquals(active, Files.readString(work.resolve(active)));
                assertEquals(backend.accessFile(), Files.readString(work.resolve(backend.accessFile())));
                for (var path : backend.files().values()) assertEquals(path, Files.readString(work.resolve(path)));
                assertEquals(profile.equals("rust-axum"), Files.exists(work.resolve("Cargo.lock")));
                assertEquals(profile.equals("typescript-fastify"), Files.exists(work.resolve("package-lock.json")));
                for (var stale : List.of("demo-custom/old", ".modux", "target", "dist", "node_modules"))
                    assertFalse(Files.exists(work.resolve(stale)));
                file(service, "dist/other.js");
                runtime.verifySources();
                Files.writeString(service.resolve(active), "changed");
                assertThrows(PortableRuntime.Failure.class, runtime::verifySources);
            }
        }
    }

    @Test void declinesUnknownProfilesAndMissingOrLinkedSource() throws Exception {
        var service = Files.createDirectory(temp.resolve("demo"));
        try (var runtime = new PortableRuntime()) {
            assertThrows(IllegalArgumentException.class, () -> runtime.prepare("other", service));
            assertThrows(IOException.class, () -> runtime.prepare("rust-axum", service));
        }
        file(service, "Cargo.toml");
        file(temp, "other/main.rs");
        Files.createSymbolicLink(service.resolve("src"), temp.resolve("other"));
        try (var runtime = new PortableRuntime()) {
            assertThrows(IOException.class, () -> runtime.prepare("rust-axum", service));
            assertFalse(Files.exists(runtime.work.resolve("src/main.rs")));
        }
    }

    @Test void newAndRemovedInputsInvalidateTheSnapshot() throws Exception {
        var service = temp.resolve("demo");
        file(service, "Cargo.toml");
        file(service, "src/main.rs");
        try (var runtime = new PortableRuntime()) {
            runtime.prepare("rust-axum", service);
            file(service, "Cargo.lock");
            assertThrows(PortableRuntime.Failure.class, runtime::verifySources);
            Files.delete(service.resolve("Cargo.lock"));
            runtime.verifySources();
            Files.delete(service.resolve("src/main.rs"));
            assertThrows(PortableRuntime.Failure.class, runtime::verifySources);
        }
    }

    @Test void privateLoopbackProcessStopsAndItsWorkspaceDisappears() throws Exception {
        var runtime = new PortableRuntime();
        try (runtime) {
            runtime.serve(helper("listen"), Duration.ofSeconds(10));
            assertEquals("127.0.0.1", runtime.baseUri().getHost());
            assertTrue(runtime.baseUri().getPort() > 0);
            assertTrue(runtime.alive());
        }
        assertFalse(runtime.alive());
        assertFalse(Files.exists(runtime.work));
        runtime.close();
    }

    @Test void failedAndTimedOutStartsLeaveNoRunningProcess() throws Exception {
        for (var mode : List.of("fail", "timeout")) {
            var runtime = new PortableRuntime();
            try (runtime) {
                var error = assertThrows(IOException.class, () -> runtime.serve(helper(mode),
                        mode.equals("fail") ? Duration.ofSeconds(10) : Duration.ofMillis(200)));
                assertFalse(error.getMessage().contains("private diagnostic"));
            }
            assertFalse(runtime.alive());
            assertFalse(Files.exists(runtime.work));
        }
    }

    private static void file(Path base, String name) throws IOException {
        var path = base.resolve(name);
        Files.createDirectories(path.getParent());
        Files.writeString(path, name);
    }

    private static List<String> helper(String mode) throws Exception {
        return List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-cp",
                Path.of(Helper.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString(),
                Helper.class.getName(), mode);
    }

    public static class Helper {
        public static void main(String[] args) throws Exception {
            switch (args[0]) {
                case "fail" -> throw new IOException("private diagnostic");
                case "timeout" -> Thread.sleep(30_000);
                case "listen" -> {
                    try (var server = new ServerSocket()) {
                        server.bind(new InetSocketAddress("127.0.0.1", Integer.parseInt(System.getenv("PORT"))));
                        while (true) server.accept().close();
                    }
                }
            }
        }
    }
}
