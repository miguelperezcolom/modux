package io.mateu.modux.modeldrivengenerator.e2e;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Model text is data, never code: the «Entradas» model with every free-text field (titles,
 * descriptions, labels, intents, messages, subjects, bodies…) holding quotes, comment delimiters,
 * template and expression markers, markup, line breaks, unicode escapes, backslashes and non-ASCII
 * characters still generates sources and configuration that parse, with the text kept — escaped —
 * in them. Generation only.
 */
@SpringBootTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class HostileModelGenerationTest {

    /** The model made hostile: a granular store folder or a single-file store. */
    Path store() {
        return HighLevelPatternsTest.STORE;
    }

    String projectId() {
        return "entradas";
    }

    int minimumInjected() {
        return 100;
    }

    int minimumHolders() {
        return 20;
    }

    /** A marker to find the text again, then everything that could end a comment, a literal or a document. */
    static final String MARK = "Zx9Mark";
    static final String HOSTILE = MARK + " \"dq\" 'sq' `bt` */ /* -- ${dollar} #{hash} %{pct} {{mustache}} <script>alert(1)</script> &amp;"
            + " \\u000a \\u0022 back\\slash ; $(cmd) ñ€😀 \u2028 :x: - [a] {b: c} # tail\nsecond line */ end";

    static final Set<String> FREE_TEXT = Set.of("description", "title", "label", "intent", "mcpDescription", "subject",
            "body", "help", "errorMessage", "message", "rationale", "text", "caption", "menuLabel", "placeholder");

    static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    Path out;
    int injected;

    @BeforeAll
    void generate() throws Exception {
        var source = store().toAbsolutePath();
        var root = Files.createTempDirectory("modux-hostile-store");
        var store = Files.isDirectory(source) ? root : root.resolve(source.getFileName().toString());
        try (Stream<Path> files = Files.walk(source)) {
            for (var f : files.toList()) {
                var target = Files.isDirectory(source) ? root.resolve(source.relativize(f).toString()) : store;
                if (Files.isDirectory(f)) { Files.createDirectories(target); continue; }
                if (!f.toString().endsWith(".yaml")) { Files.copy(f, target); continue; }
                var tree = YAML.readTree(f.toFile());
                injectStore(tree, Files.isDirectory(source));
                YAML.writeValue(target.toFile(), tree);
            }
        }
        repository.loadFrom(store.toString());
        out = Files.createTempDirectory("modux-hostile");
        generateCodeUseCase.handle(new GenerateCodeCommand(projectId(), out.toString(), null, false));
    }

    @AfterAll
    void restore() {
        repository.loadFrom(HighLevelPatternsTest.STORE.toString());
    }

    /** A granular file is one element; a single-file store holds lists of elements under its top-level keys. */
    private void injectStore(JsonNode root, boolean granular) {
        if (granular) {
            inject(root, Boolean.TRUE);
        } else if (root instanceof ObjectNode object) {
            object.fields().forEachRemaining(e -> {
                if (e.getValue().isArray()) e.getValue().forEach(element -> inject(element, Boolean.TRUE));
                else inject(e.getValue(), Boolean.FALSE);
            });
        }
    }

    /** Every free-text field gets the hostile text; every element a description, every use case an MCP description. */
    private void inject(JsonNode node, Boolean element) {
        if (node instanceof ObjectNode object) {
            var names = new ArrayList<String>();
            object.fieldNames().forEachRemaining(names::add);
            for (var name : names) {
                var value = object.get(name);
                if (name.equals("templateFields")) continue; // field references, not text
                if (FREE_TEXT.contains(name) && value.isTextual()) {
                    object.put(name, HOSTILE + " (" + name + " " + injected + ")");
                    injected++;
                } else {
                    inject(value, Boolean.FALSE);
                }
            }
            if (element && object.has("id") && !object.has("description") && object.has("name")) {
                object.put("description", HOSTILE + " (description)");
                injected++;
            }
            if (element && object.has("steps") && object.has("name") && !object.has("mcpDescription") && !object.has("triggerEvent")
                    && !object.has("triggerAggregateId")) {
                object.put("mcpDescription", HOSTILE + " (mcp)");
                injected++;
            }
        } else if (node != null && node.isArray()) {
            node.forEach(child -> inject(child, Boolean.FALSE));
        }
    }

    private List<Path> files(String suffix) throws Exception {
        try (var s = Files.walk(out)) {
            return s.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(suffix))
                    .filter(p -> !p.toString().contains("/node_modules/") && !p.toString().contains("/target/")).toList();
        }
    }

    @Test
    void the_model_really_is_hostile() {
        assertThat(injected).isGreaterThan(minimumInjected());
    }

    @Test
    void every_generated_java_source_parses() throws Exception {
        var sources = files(".java");
        assertThat(sources).hasSizeGreaterThan(10);
        var compiler = ToolProvider.getSystemJavaCompiler();
        var problems = new ArrayList<String>();
        try (var fm = compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
            for (var file : sources) {
                var diagnostics = new DiagnosticCollector<JavaFileObject>();
                var task = (com.sun.source.util.JavacTask) compiler.getTask(null, fm, diagnostics, List.of("-proc:none"), null,
                        fm.getJavaFileObjects(file.toFile()));
                task.parse();
                diagnostics.getDiagnostics().stream()
                        .filter(d -> d.getKind() == javax.tools.Diagnostic.Kind.ERROR)
                        .forEach(d -> problems.add(out.relativize(file) + ":" + d.getLineNumber() + " " + d.getMessage(null)));
            }
        }
        assertThat(problems).isEmpty();
    }

    /** Java reads \\uXXXX before anything else, even in comments: no unicode escape may survive unescaped. */
    @Test
    void no_unicode_escape_from_the_model_reaches_java_unescaped() throws Exception {
        var live = Pattern.compile("(?<!\\\\)(\\\\\\\\)*\\\\u+00(0a|22)");
        var offenders = new ArrayList<String>();
        for (var file : files(".java")) {
            var text = Files.readString(file);
            if (text.contains(MARK) && live.matcher(text).find()) offenders.add(out.relativize(file).toString());
        }
        assertThat(offenders).isEmpty();
    }

    @Test
    void every_generated_yaml_and_json_document_parses() throws Exception {
        var problems = new ArrayList<String>();
        for (var suffix : List.of(".yaml", ".yml")) {
            for (var file : files(suffix)) {
                try (var parser = YAML.getFactory().createParser(file.toFile())) {
                    YAML.readValues(parser, JsonNode.class).readAll();
                } catch (Exception e) {
                    problems.add(out.relativize(file) + ": " + e.getMessage().lines().findFirst().orElse(""));
                }
            }
        }
        for (var file : files(".json")) {
            try {
                JSON.readTree(file.toFile());
            } catch (Exception e) {
                problems.add(out.relativize(file) + ": " + e.getMessage().lines().findFirst().orElse(""));
            }
        }
        assertThat(problems).isEmpty();
    }

    @Test
    void no_model_text_breaks_out_of_html_or_shell() throws Exception {
        var offenders = new ArrayList<String>();
        for (var suffix : List.of(".html", ".sh", ".properties", ".sql", ".md", ".feature", ".tf", ".xml")) {
            for (var file : files(suffix)) {
                var text = Files.readString(file);
                if (suffix.equals(".html") && text.contains("<script>alert(1)</script>")) offenders.add(out.relativize(file) + " (markup)");
                if (suffix.equals(".sh") && text.contains(MARK)) offenders.add(out.relativize(file) + " (shell)");
                if (suffix.equals(".sql") && text.contains(MARK) && text.contains("second line */ end")) offenders.add(out.relativize(file) + " (sql)");
                if (suffix.equals(".xml") && text.contains("<script>alert(1)</script>")) offenders.add(out.relativize(file) + " (xml)");
            }
        }
        assertThat(offenders).isEmpty();
    }

    @Test
    void the_text_is_kept_not_dropped() throws Exception {
        var holders = 0;
        for (var file : files(".java")) if (Files.readString(file).contains(MARK)) holders++;
        assertThat(holders).as("generated sources carrying the model's text").isGreaterThan(minimumHolders());
    }
}
