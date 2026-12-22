package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The drawing of a page as a file of Mateu's own visual editor. The first drawing is the very tree
 * the generated Java builds ({@link ComponentTreeJava}): its builder calls and Mateu's YAML have one
 * shape, a type and its properties, so nothing is translated twice. From then on the file belongs
 * to whoever draws; what binds it to the page are the ids of its fields and of its actions.
 */
final class MateuLayout {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory()
            .disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER)
            .enable(YAMLGenerator.Feature.MINIMIZE_QUOTES));

    /** What a drawing cannot hold: a piece made of generated code, such as a list. */
    static final class NotDrawable extends RuntimeException {
        NotDrawable(String what) { super(what); }
    }

    private MateuLayout() {}

    static String draw(String expression, String pageClass) {
        var parser = new Parser(expression);
        var layout = parser.value();
        parser.end();
        var file = new LinkedHashMap<String, Object>();
        file.put("viewModel", pageClass);
        file.put("layout", layout);
        try {
            return YAML.writeValueAsString(file);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** The fields and the actions a drawing names. */
    record Names(Set<String> fields, Set<String> actions) {}

    static Names names(String yaml) throws IOException {
        var names = new Names(new TreeSet<>(), new TreeSet<>());
        collect(YAML.readTree(yaml), names);
        return names;
    }

    private static void collect(JsonNode node, Names names) {
        if (node == null) return;
        if (node.path("type").asText().equals("FormField") && node.path("id").isTextual()) names.fields().add(node.get("id").asText());
        if (node.path("actionId").isTextual()) names.actions().add(node.get("actionId").asText());
        node.forEach(child -> collect(child, names));
    }

    /** A file under specs/ui and nowhere else, whatever the model says. */
    static boolean validName(String file) {
        return file != null && file.matches("[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*(\\.ui)?\\.ya?ml");
    }

    /** Reads the subset of Java {@link ComponentTreeJava} writes. */
    private static final class Parser {
        private final String s;
        private int at;

        Parser(String s) { this.s = s; }

        void end() {
            blank();
            if (at < s.length()) throw new NotDrawable(rest());
        }

        Object value() {
            blank();
            if (s.charAt(at) == '"') return string();
            if (s.startsWith("new Breadcrumb(", at)) {
                at += "new Breadcrumb".length();
                var args = arguments();
                return new LinkedHashMap<>(Map.of("text", args.get(0), "link", args.get(1)));
            }
            if (s.startsWith("new ", at)) throw new NotDrawable(rest());
            var from = at;
            while (at < s.length() && (Character.isLetterOrDigit(s.charAt(at)) || "_.-".indexOf(s.charAt(at)) >= 0)) at++;
            var word = s.substring(from, at);
            if (word.equals("List.of")) return arguments();
            if (word.startsWith("LocalDate.")) {
                // sample content: any day will do, as in the page modux draws
                while (at < s.length() && s.charAt(at) == '(') {
                    arguments();
                    while (at < s.length() && (Character.isLetter(s.charAt(at)) || s.charAt(at) == '.')) at++;
                }
                return java.time.LocalDate.now().toString();
            }
            if (word.endsWith(".builder")) return built(word.substring(0, word.length() - ".builder".length()));
            if (word.equals("true") || word.equals("false")) return Boolean.valueOf(word);
            if (word.matches("-?\\d+")) return Integer.valueOf(word);
            if (word.matches("-?\\d+\\.\\d+")) return Double.valueOf(word);
            if (word.matches("[A-Z]\\w*\\.\\w+")) return word.substring(word.indexOf('.') + 1); // an enum's constant
            at = from;
            throw new NotDrawable(rest());
        }

        private Map<String, Object> built(String type) {
            var out = new LinkedHashMap<String, Object>();
            out.put("type", type);
            arguments();
            while (true) {
                blank();
                if (at >= s.length() || s.charAt(at) != '.') throw new NotDrawable(rest());
                var from = ++at;
                while (Character.isLetterOrDigit(s.charAt(at))) at++;
                var name = s.substring(from, at);
                var args = arguments();
                if (name.equals("build")) return out;
                if (args.size() != 1) throw new NotDrawable(type + "." + name);
                out.put(name, args.getFirst());
            }
        }

        private List<Object> arguments() {
            blank();
            if (at >= s.length() || s.charAt(at) != '(') throw new NotDrawable(rest());
            at++;
            var out = new ArrayList<Object>();
            while (true) {
                blank();
                if (s.charAt(at) == ')') { at++; return out; }
                if (s.charAt(at) == ',') { at++; continue; }
                out.add(value());
            }
        }

        private String string() {
            var from = at++;
            while (s.charAt(at) != '"') at += s.charAt(at) == '\\' ? 2 : 1;
            return s.substring(from + 1, at++).translateEscapes();
        }

        private void blank() {
            while (at < s.length() && Character.isWhitespace(s.charAt(at))) at++;
        }

        private String rest() {
            return s.substring(Math.min(at, s.length()), Math.min(at + 60, s.length()));
        }
    }
}
