package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What the templates leave to {@link JavaTidy}: braces, and imports nobody names. */
class JavaTidyTest {

    private static String method(String body) {
        return "class A {\n    void a() {\n" + body + "    }\n}\n";
    }

    @Test
    void whatAnIfOrALoopDoesGoesBetweenBraces() {
        assertEquals(method("""
                        if (a) {
                            return;
                        }
                        for (var x : xs) {
                            if (x > 1) {
                                b(x);
                            } else if (x > 0) {
                                c(x);
                            } else {
                                d(x);
                            }
                        }
                        while (more()) {
                            next();
                        }
                """), JavaTidy.braced(method("""
                        if (a) return;
                        for (var x : xs)
                            if (x > 1) b(x);
                            else if (x > 0) c(x);
                            else d(x);
                        while (more()) next();
                """)));
    }

    @Test
    void aLambdaInsideOneThatHasNoneAndACommentStayWhereTheyWere() {
        assertEquals(method("""
                        if (a) { // because
                            run(() -> {
                                if (b) {
                                    c();
                                }
                            });
                        }
                        if (d) {
                            e();
                        } // the last one
                """), JavaTidy.braced(method("""
                        if (a) { // because
                            run(() -> {
                                if (b) c();
                            });
                        }
                        if (d) e(); // the last one
                """)));
    }

    @Test
    void whatHasThemOrCannotBeReadStaysAsItIs() {
        var fine = method("        do {\n            a();\n        } while (b);\n");
        assertEquals(fine, JavaTidy.braced(fine));
        assertEquals("class A { if (", JavaTidy.braced("class A { if ("));
    }

    @Test
    void onlyWhatIsNamedIsImportedAndOnlyOnce() {
        assertEquals("""
                package a;

                import java.util.List;
                import java.util.Set;
                import java.util.function.*;
                import static java.util.Map.entry;

                /** Like a {@link Set}. */
                class A { List<String> a = b(entry("Optional", java.util.Map.of())); }
                """, JavaTidy.withoutUnusedImports("""
                package a;

                import java.util.List;
                import java.util.List;
                import java.util.Map;
                import java.util.Optional;
                import java.util.Set;
                import java.util.function.*;
                import static java.util.Map.entry;

                /** Like a {@link Set}. */
                class A { List<String> a = b(entry("Optional", java.util.Map.of())); }
                """));
    }

    @Test
    void aTextOfAnyLengthIsRead() {
        var source = "import a.Used;\nimport a.List;\n\nclass A {\n    Used a = \"List \\\" " + "x".repeat(200_000) + "\";\n}\n";
        assertEquals(source.replace("import a.List;\n", ""), JavaTidy.withoutUnusedImports(source));
    }
}
