package io.mateu.modux.modeldrivengenerator.e2e;

import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeCommand;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.GenerateCodeUseCase;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.TemplateEscapes;
import io.mateu.modux.modeldrivengenerator.infra.out.persistence.file.CommonFileRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import javax.tools.DiagnosticCollector;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Model text that lands in generated comments stays a comment: descriptions and expressions holding a
 * comment terminator, a line break or a unicode escape produce sources that still parse, with the
 * text inside the comment.
 */
@SpringBootTest
class ModelTextEscapingGenerationTest {

    static {
        System.setProperty("modux.model-file",
                new java.io.File("src/test/resources/examples/api-only-store.yaml").getAbsolutePath());
    }

    static final String TEXT = "ends here */ class X {} /* and\\nnext \\\\u000a line";

    @Autowired
    GenerateCodeUseCase generateCodeUseCase;

    @Autowired
    CommonFileRepository repository;

    @Test
    void the_comment_helper_keeps_text_inside_the_comment() {
        assertThat(TemplateEscapes.javaComment("a */ b")).isEqualTo("a * / b");
        assertThat(TemplateEscapes.javaComment("a\nb\rc")).isEqualTo("a b c");
        assertThat(TemplateEscapes.javaComment("a \\u000a b")).isEqualTo("a \\\\u000a b");
        assertThat(TemplateEscapes.javaComment(null)).isEmpty();
    }

    @Test
    void each_target_has_its_helper() {
        assertThat(TemplateEscapes.javaString("a\"b\\c\nd\u2028")).isEqualTo("a\\\"b\\\\c\\nd\\u2028");
        assertThat(TemplateEscapes.javaString("\\u000a")).isEqualTo("\\\\u000a");
        assertThat(TemplateEscapes.yamlString("a: \"b\" # c\nd")).isEqualTo("\"a: \\\"b\\\" # c\\nd\"");
        assertThat(TemplateEscapes.xmlText("<a href=\"x\">&</a>")).isEqualTo("&lt;a href=&quot;x&quot;&gt;&amp;&lt;/a&gt;");
        assertThat(TemplateEscapes.markdownText("<script>*x*</script>\n# [a](b) | c")).isEqualTo("\\<script\\>*x*\\</script\\> # \\[a\\](b) \\| c");
        assertThat(TemplateEscapes.markdownText("# title")).isEqualTo("\\# title");
        assertThat(TemplateEscapes.sqlComment("a\n-- b */ /* c")).isEqualTo("a - - b * / / * c");
        assertThat(TemplateEscapes.shellWord("it's $(x)")).isEqualTo("'it'\\''s $(x)'");
    }

    @Test
    void business_rule_texts_generate_sources_that_parse() throws Exception {
        var dir = Files.createTempDirectory("modux-escaping");
        var yaml = Files.readString(Path.of("src/test/resources/examples/ecommerce-store.yaml"))
                .replace("description: \"Flag large orders as priority\"", "description: \"" + TEXT + "\"")
                .replace("description: \"order total over 1000\"", "description: \"" + TEXT + "\"")
                .replace("description: \"flag as priority\"", "description: \"" + TEXT + "\"");
        assertThat(yaml).contains(TEXT);
        var store = dir.resolve("store.yaml");
        Files.writeString(store, yaml);
        repository.loadFrom(store.toString());
        var output = Files.createDirectories(dir.resolve("out"));
        generateCodeUseCase.handle(new GenerateCodeCommand("ecommerce", output.toString(), null, true));

        List<Path> sources;
        try (var files = Files.walk(output)) {
            sources = files.filter(p -> p.getFileName().toString().matches(".*PriorityOrder.*\\.java")).toList();
        }
        assertThat(sources).hasSizeGreaterThanOrEqualTo(3);
        for (var source : sources) {
            var text = Files.readString(source);
            assertThat(text).as(source.toString()).doesNotContain("*/ class X")
                    // a unicode escape only when its backslash is not itself escaped
                    .doesNotContainPattern("(?<!\\\\)\\\\u000a");
            assertThat(parseErrors(source)).as(source + "\n" + text).isEmpty();
        }
    }

    /** Syntax only: the generated file parses as Java (no classpath needed). */
    private static List<String> parseErrors(Path source) throws Exception {
        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var fm = compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
            var task = (com.sun.source.util.JavacTask) compiler.getTask(null, fm, diagnostics, List.of("-proc:none"), null,
                    fm.getJavaFileObjects(source.toFile()));
            task.parse();
        }
        return diagnostics.getDiagnostics().stream()
                .filter(d -> d.getKind() == javax.tools.Diagnostic.Kind.ERROR)
                .map(d -> d.getLineNumber() + ": " + d.getMessage(null)).toList();
    }
}
