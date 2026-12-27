package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.DoWhileLoopTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ForLoopTree;
import com.sun.source.tree.IfTree;
import com.sun.source.tree.StatementTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.WhileLoopTree;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreeScanner;
import com.sun.source.util.Trees;

import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

/**
 * What every template would have to take care of on its own: what an {@code if} or a loop does goes
 * between braces, and a file imports only what it names, once. It uses the compiler's public API, so —
 * unlike google-java-format — it works in any JVM that has a compiler, the one Maven runs in included.
 * A file it cannot read stays as it is.
 */
final class JavaTidy {

    private static final Pattern IMPORT = Pattern.compile("(?m)^import\\s+(?:static\\s+)?[\\w.]+?\\.(\\w+|\\*)\\s*;[ \\t]*\\R");

    /** Text between quotes, which names nothing. The possessive loop does not recurse: a long text would overflow the stack. */
    private static final Pattern TEXT = Pattern.compile("(?s:\"\"\".*?\"\"\")|'(?:\\\\.|[^'\\\\])'|\"(?:\\\\.|[^\"\\\\\\n])*+\"");

    private JavaTidy() {
    }

    static String tidy(String source) {
        return braced(withoutUnusedImports(source));
    }

    static String withoutUnusedImports(String source) {
        var code = TEXT.matcher(IMPORT.matcher(source).replaceAll("")).replaceAll("\"\"");
        var seen = new LinkedHashSet<String>();
        return IMPORT.matcher(source).replaceAll(found -> {
            var name = found.group(1);
            var used = name.equals("*") || Pattern.compile("(?<![\\w$.])" + name + "(?![\\w$])").matcher(code).find();
            return used && seen.add(found.group().strip()) ? java.util.regex.Matcher.quoteReplacement(found.group()) : "";
        });
    }

    private record Edit(int from, int to, String text) {
    }

    static String braced(String source) {
        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) return source;
        var edits = edits(compiler, source);
        // stable: of the ones that end at the same place, the innermost goes first
        edits.sort(Comparator.comparingInt(Edit::from));
        var out = new StringBuilder(source.length() + 64 * edits.size());
        int at = 0;
        for (var edit : edits) {
            out.append(source, at, Math.max(at, edit.from())).append(edit.text());
            at = Math.max(at, edit.to());
        }
        return out.append(source, at, source.length()).toString();
    }

    private static List<Edit> edits(JavaCompiler compiler, String source) {
        var file = new SimpleJavaFileObject(URI.create("string:///Generated.java"), JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return source;
            }
        };
        var problems = new DiagnosticCollector<JavaFileObject>();
        var task = (JavacTask) compiler.getTask(null, null, problems, List.of("-proc:none"), null, List.of(file));
        try {
            var units = task.parse().iterator();
            if (!units.hasNext() || problems.getDiagnostics().stream().anyMatch(d -> d.getKind() == javax.tools.Diagnostic.Kind.ERROR)) {
                return new ArrayList<>();
            }
            var unit = units.next();
            var scanner = new Bodies(source, unit, Trees.instance(task).getSourcePositions());
            scanner.scan(unit, null);
            return scanner.edits;
        } catch (java.io.IOException e) {
            return new ArrayList<>();
        }
    }

    /** The bodies without braces, and what has to be written around each. */
    private static final class Bodies extends TreeScanner<Void, Void> {

        private final String source;
        private final CompilationUnitTree unit;
        private final SourcePositions positions;
        private final List<Edit> edits = new ArrayList<>();
        /** The statements being wrapped around the current one: where each one's owner starts. */
        private final List<Integer> around = new ArrayList<>();

        Bodies(String source, CompilationUnitTree unit, SourcePositions positions) {
            this.source = source;
            this.unit = unit;
            this.positions = positions;
        }

        @Override
        public Void visitIf(IfTree node, Void unused) {
            scan(node.getCondition(), null);
            var otherwise = node.getElseStatement();
            body(node, node.getThenStatement(), otherwise);
            if (otherwise instanceof IfTree) scan(otherwise, null);
            else body(node, otherwise, null);
            return null;
        }

        @Override
        public Void visitForLoop(ForLoopTree node, Void unused) {
            scan(node.getInitializer(), null);
            scan(node.getCondition(), null);
            scan(node.getUpdate(), null);
            body(node, node.getStatement(), null);
            return null;
        }

        @Override
        public Void visitEnhancedForLoop(EnhancedForLoopTree node, Void unused) {
            scan(node.getExpression(), null);
            body(node, node.getStatement(), null);
            return null;
        }

        @Override
        public Void visitWhileLoop(WhileLoopTree node, Void unused) {
            scan(node.getCondition(), null);
            body(node, node.getStatement(), null);
            return null;
        }

        @Override
        public Void visitDoWhileLoop(DoWhileLoopTree node, Void unused) {
            body(node, node.getStatement(), null);
            scan(node.getCondition(), null);
            return null;
        }

        private void body(Tree owner, StatementTree body, StatementTree otherwise) {
            if (body == null) return;
            if (body.getKind() == Tree.Kind.BLOCK) {
                scan(body, null);
                return;
            }
            int start = (int) positions.getStartPosition(unit, body), end = (int) positions.getEndPosition(unit, body);
            int ownerStart = (int) positions.getStartPosition(unit, owner);
            var indent = indentOf(ownerStart) + "    ".repeat((int) around.stream().filter(o -> lineOf(o) == lineOf(ownerStart)).count());
            // up to the end of the condition, unless there is a comment in between
            int before = start;
            while (Character.isWhitespace(source.charAt(before - 1))) before--;
            if (source.substring(lineOf(before - 1), before).contains("//")) edits.add(new Edit(start, start, "{\n" + indent + "    "));
            else edits.add(new Edit(before, start, " {\n" + indent + "    "));
            around.add(ownerStart);
            scan(body, null);
            around.remove(around.size() - 1);
            int after = end;
            if (otherwise != null) {
                while (Character.isWhitespace(source.charAt(after))) after++;
                if (!source.startsWith("else", after)) after = end;
            }
            edits.add(new Edit(end, after, "\n" + indent + "}" + (after > end ? " " : "")));
        }

        private int lineOf(int position) {
            return source.lastIndexOf('\n', Math.max(0, position - 1)) + 1;
        }

        private String indentOf(int position) {
            int line = lineOf(position), text = line;
            while (text < source.length() && (source.charAt(text) == ' ' || source.charAt(text) == '\t')) text++;
            return source.substring(line, text);
        }
    }
}
