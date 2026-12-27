package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The generated gateway drops the browser's Authorization for the workflow forms app and puts the
 * signed-in user there instead (IdentityBridge). Which requests are the forms app's is decided by
 * isFormsPath, on the path as the gateway routes it: this runs the very method the template writes
 * against the spellings a client could use to reach /_forms without being recognised — encoded
 * characters (once, twice), path parameters, dot segments, case, empty segments — and the malformed
 * ones, which must count as the forms app's (closed by default).
 */
class FormsPathOfTheGatewayTest {

    static Method isFormsPath;

    @BeforeAll
    static void compileTheGeneratedMethod() throws Exception {
        var template = Files.readString(Path.of("src/main/resources/templates/gateway-identity-bridge.ftl"));
        var start = template.indexOf("    static boolean isFormsPath(String uri) {");
        assertThat(start).as("the template writes isFormsPath").isPositive();
        var end = template.indexOf("\n    }\n", start) + "\n    }\n".length();
        var method = template.substring(start, end);
        assertThat(method).as("plain Java, no template expressions").doesNotContain("${", "<#");
        var source = "import java.nio.charset.StandardCharsets;\npublic class Bridge {\n" + method + "\n}\n";

        var out = Files.createTempDirectory("forms-path");
        var compiler = ToolProvider.getSystemJavaCompiler();
        var files = compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8);
        files.setLocation(javax.tools.StandardLocation.CLASS_OUTPUT, List.of(out.toFile()));
        JavaFileObject unit = new SimpleJavaFileObject(URI.create("string:///Bridge.java"), JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) throws IOException {
                return source;
            }
        };
        assertThat(compiler.getTask(null, files, null, null, null, List.of(unit)).call()).as("compiles").isTrue();
        var loader = new URLClassLoader(new java.net.URL[]{out.toUri().toURL()}, FormsPathOfTheGatewayTest.class.getClassLoader());
        isFormsPath = loader.loadClass("Bridge").getDeclaredMethod("isFormsPath", String.class);
        isFormsPath.setAccessible(true);
    }

    static boolean forms(String uri) throws Exception {
        return (boolean) isFormsPath.invoke(null, uri);
    }

    @Test
    void every_spelling_of_the_forms_app_is_the_forms_app() throws Exception {
        for (var uri : List.of(
                "/_forms", "/_forms/", "/_forms/tasks/1",
                "/%5fforms/tasks", "/%5Fforms/tasks", "/_%66orms/x",          // encoded once
                "/%255fforms/tasks", "/%25255fforms/x",                         // encoded twice, three times
                "/_forms;jsessionid=1/tasks", "/_forms;x=%2f/tasks",            // path parameters
                "/./_forms/tasks", "/x/../_forms/tasks", "/x/%2e%2e/_forms/y",  // dot segments, plain and encoded
                "//_forms/tasks", "/_FORMS/tasks", "/_Forms/x",                 // empty segments, case
                "/api/..%2f_forms/x")) {                                         // an encoded slash: unreadable
            assertThat(forms(uri)).as(uri).isTrue();
        }
    }

    @Test
    void what_cannot_be_read_counts_as_the_forms_app() throws Exception {
        for (var uri : java.util.Arrays.asList(null, "/%zz/x", "/%", "/..", "/../_forms", "/a%5cb", "/%252f/x")) {
            assertThat(forms(uri)).as(String.valueOf(uri)).isTrue();
        }
    }

    @Test
    void the_other_routes_keep_the_browsers_authorization() throws Exception {
        for (var uri : List.of("/", "/ventas/mateu/v3/sync", "/api/pedidos", "/forms/x", "/x/_forms", "/_formsx/y", "/x/_forms/..")) {
            assertThat(forms(uri)).as(uri).isFalse();
        }
    }
}
