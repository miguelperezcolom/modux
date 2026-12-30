package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import java.util.Map;

/** Closed list of templates and output locations. Paths are never taken from an AI response. */
public record PortableBackend(String folder, String extension, String command, Map<String, String> files) {
    public static PortableBackend of(String profile) {
        return switch (profile) {
            case "java-quarkus", "java-micronaut" -> new PortableBackend("java", "java",
                    "mvn clean package && java -jar target/" + (profile.equals("java-quarkus") ? "quarkus-app/quarkus-run.jar" : "service.jar"),
                    Map.of("pom.xml", "pom.xml", "App.java", "src/main/java/app/App.java",
                            "application.properties", "src/main/resources/application.properties"));
            case "rust-axum" -> new PortableBackend("rust", "rs", "cargo run",
                    Map.of("Cargo.toml", "Cargo.toml", "main.rs", "src/main.rs"));
            case "csharp-aspnetcore" -> new PortableBackend("csharp", "cs", "dotnet run --project Service.csproj",
                    Map.of("Service.csproj", "Service.csproj", "Program.cs", "Program.cs"));
            case "typescript-fastify" -> new PortableBackend("ts", "ts", "npm install && npm run build && npm start",
                    Map.of("main.ts", "main.ts", "package.json", "package.json", "tsconfig.json", "tsconfig.json"));
            case "python-fastapi" -> new PortableBackend("python", "py",
                    "python3 -m venv .venv && .venv/bin/python -m pip install -r requirements.txt && .venv/bin/python main.py",
                    Map.of("main.py", "main.py", "requirements.txt", "requirements.txt"));
            default -> throw new IllegalArgumentException("Unknown portable profile " + profile);
        };
    }

    /** Only emitted when a declared operation requires Modux Access. */
    public String accessFile() {
        return switch (folder) {
            case "java" -> "src/main/java/app/ModuxAccess.java";
            case "rust" -> "src/modux_access.rs";
            case "csharp", "ts", "python" -> "modux_access." + extension;
            default -> throw new IllegalArgumentException("Unknown portable backend");
        };
    }

    public String ruleHook(String slug, String profile, String operation) {
        var path = hook(slug, profile, operation);
        return path.substring(0, path.lastIndexOf('/') + 1) + "rules/" + operation
                + (folder.equals("java") ? "Rules" : "") + "." + extension;
    }

    public String hook(String slug, String profile, String operation) {
        if (!slug.matches("[a-z][a-z0-9-]*") || !operation.matches("[A-Z][a-zA-Z0-9]*") || !equals(of(profile))) {
            throw new IllegalArgumentException("Invalid portable hook identity");
        }
        var dir = slug + "-custom/" + (folder.equals("rust") ? folder : profile) + "/";
        return dir + (folder.equals("java") ? "app/" + operation + "Hook" : operation) + "." + extension;
    }
}
