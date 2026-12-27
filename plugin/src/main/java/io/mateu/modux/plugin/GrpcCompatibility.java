package io.mateu.modux.plugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Append-only gate for the exact proto3 subset emitted by GrpcContracts. Keep the reader strict so
 * a new construct needs a compatibility decision before a build can report success. JDK only,
 * so a release job can also launch this source file directly.
 */
public final class GrpcCompatibility {
    private GrpcCompatibility() {}

    public static void main(String[] args) {
        if (args.length != 2) {
            System.err.println("Usage: java GrpcCompatibility.java RELEASED_GRPC_DIR CURRENT_GRPC_DIR");
            System.exit(2);
        }
        try {
            var issues = compare(Path.of(args[0]), Path.of(args[1]));
            issues.forEach(System.err::println);
            if (!issues.isEmpty()) System.exit(1);
            System.out.println("gRPC contracts are append-only");
        } catch (IOException | IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.exit(2);
        }
    }

    static List<String> compare(Path released, Path current) throws IOException {
        if (Files.isSameFile(released, current)) throw new IOException("Use separate released and current directories");
        var before = read(released);
        var after = read(current);
        var issues = new ArrayList<String>();
        before.forEach((file, contract) -> {
            var next = after.get(file);
            if (next == null) {
                issues.add(file + " removed");
                return;
            }
            contract.forEach((key, original) -> {
                var value = next.get(key);
                if (value == null) issues.add(file + " " + key + " removed");
                else if (!original.equals(value)) issues.add(file + " " + key + " changed from " + original + " to " + value);
            });
        });
        return List.copyOf(issues);
    }

    private static Map<String, Map<String, String>> read(Path dir) throws IOException {
        var result = new TreeMap<String, Map<String, String>>();
        try (var files = Files.list(dir)) {
            for (var file : files.filter(p -> p.toString().endsWith(".proto")).sorted().toList()) {
                result.put(file.getFileName().toString(), new Reader(file).contract());
            }
        }
        if (result.isEmpty()) throw new IOException("No generated .proto files in " + dir);
        return result;
    }

    private static final class Reader {
        private static final String NAME = "([A-Za-z_][A-Za-z0-9_]*)";
        private static final String PACKAGE = "([A-Za-z_][A-Za-z0-9_]*(?:\\.[A-Za-z_][A-Za-z0-9_]*)*)";
        private static final Pattern RPC = Pattern.compile("rpc " + NAME + " \\(" + NAME + "\\) returns \\(" + NAME + "\\);");
        private static final Pattern FIELD = Pattern.compile("(?:(optional|repeated) )?" + NAME + " " + NAME + " = ([1-9][0-9]*);");
        private static final Set<String> SCALARS = Set.of("string", "int32", "bool", "double");

        private final Path file;
        private final List<String> lines;
        private final Map<String, String> entries = new LinkedHashMap<>();
        private final Set<String> references = new java.util.LinkedHashSet<>();
        private int index;

        Reader(Path file) throws IOException {
            this.file = file;
            lines = Files.readAllLines(file).stream().map(String::strip)
                    .filter(line -> !line.isEmpty() && !line.startsWith("//")).toList();
        }

        Map<String, String> contract() throws IOException {
            expect("syntax = \"proto3\";");
            add("package", name("package " + PACKAGE + ";"));
            expect("option java_multiple_files = true;");
            add("java_package", name("option java_package = \"" + PACKAGE + "\";"));
            add("service", name("service " + NAME + " \\{"));
            String line;
            while (!(line = next()).equals("}")) {
                var rpc = RPC.matcher(line);
                if (!rpc.matches()) throw invalid(line);
                add("rpc " + rpc.group(1), rpc.group(2) + " -> " + rpc.group(3));
                references.add(rpc.group(2));
                references.add(rpc.group(3));
            }
            if (references.isEmpty()) throw invalid("empty service");
            while (index < lines.size()) {
                var message = name("message " + NAME + " \\{");
                add("message " + message, message);
                int number = 1;
                while (!(line = next()).equals("}")) {
                    var field = FIELD.matcher(line);
                    if (!field.matches()) throw invalid(line);
                    if (!Integer.toString(number).equals(field.group(4))) {
                        throw invalid(message + " expected field number " + number + " in " + line);
                    }
                    var type = field.group(2);
                    var label = field.group(1);
                    if (!"repeated".equals(label) && SCALARS.contains(type) != "optional".equals(label)) throw invalid(line);
                    if (!SCALARS.contains(type)) references.add(type);
                    add(message + "." + field.group(3), (label == null ? "" : label + " ") + type + " = " + number++);
                }
            }
            for (var ref : references) if (!entries.containsKey("message " + ref)) throw invalid("missing message " + ref);
            return entries;
        }

        private void add(String key, String value) throws IOException {
            if (entries.putIfAbsent(key, value) != null) throw invalid("duplicate " + key);
        }

        private String next() throws IOException {
            if (index >= lines.size()) throw invalid("unexpected end");
            return lines.get(index++);
        }

        private void expect(String declaration) throws IOException {
            var line = next();
            if (!line.equals(declaration)) throw invalid(line);
        }

        private String name(String regex) throws IOException {
            var line = next();
            var matcher = Pattern.compile(regex).matcher(line);
            if (!matcher.matches()) throw invalid(line);
            return matcher.group(1);
        }

        private IOException invalid(String detail) {
            return new IOException(file + " is outside the generated gRPC format: " + detail);
        }
    }
}
