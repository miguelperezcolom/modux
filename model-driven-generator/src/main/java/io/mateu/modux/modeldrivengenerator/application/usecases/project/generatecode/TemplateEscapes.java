package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import freemarker.template.TemplateMethodModelEx;
import freemarker.template.TemplateModelException;
import freemarker.template.utility.DeepUnwrap;

import java.util.List;
import java.util.Map;

/**
 * Model text written into generated sources stays text: helpers every template can call, for the
 * places a value lands in. Java string literals use FreeMarker's own {@code ?j_string}.
 */
public final class TemplateEscapes {

    private TemplateEscapes() {}

    /**
     * Text inside a Java comment ({@code //} or Javadoc): one line, a comment terminator broken up,
     * and every backslash doubled — Java reads unicode escapes even inside comments, and a doubled
     * backslash never starts one.
     */
    public static String javaComment(String text) {
        if (text == null) return "";
        var out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            var c = text.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '\r', '\n', '\u2028', '\u2029', '\u0085' -> out.append(' ');
                case '/' -> out.append(i > 0 && text.charAt(i - 1) == '*' ? " /" : "/");
                default -> out.append(Character.isISOControl(c) ? ' ' : c);
            }
        }
        return out.toString();
    }

    /**
     * The content of a Java string literal (between its quotes): backslashes and quotes escaped,
     * line breaks and other control characters as escapes — so a unicode escape in the text stays
     * text and the literal always ends where the template ends it.
     */
    public static String javaString(String text) {
        if (text == null) return "";
        var out = new StringBuilder(text.length() + 8);
        for (int i = 0; i < text.length(); i++) {
            var c = text.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '"' -> out.append("\\\"");
                case '\'' -> out.append("\\'");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (Character.isISOControl(c) || c == '\u2028' || c == '\u2029') out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        return out.toString();
    }

    /** The same text as a complete Java string literal, quotes included. */
    public static String javaStringLiteral(String text) {
        return "\"" + javaString(text) + "\"";
    }

    /**
     * A YAML scalar that is always read back as exactly this text: double-quoted, with the
     * characters YAML gives a meaning to escaped.
     */
    public static String yamlString(String text) {
        if (text == null) return "\"\"";
        var out = new StringBuilder("\"");
        for (int i = 0; i < text.length(); i++) {
            var c = text.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '"' -> out.append("\\\"");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (Character.isISOControl(c) || c == '\u2028' || c == '\u2029' || c == '\u0085') out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        return out.append('"').toString();
    }

    /** Text inside an SQL {@code --} comment: one line, no comment delimiters. */
    public static String sqlComment(String text) {
        if (text == null) return "";
        return javaComment(text).replace("/*", "/ *").replace("--", "- -");
    }

    /** Text inside XML/HTML content or a double-quoted attribute. */
    public static String xmlText(String text) {
        if (text == null) return "";
        var out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            var c = text.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&apos;");
                default -> out.append(Character.isISOControl(c) && c != '\n' && c != '\t' ? ' ' : c);
            }
        }
        return out.toString();
    }

    /**
     * Text inside a Markdown paragraph or table cell: one line, no raw HTML, no links or images, no
     * code spans, no cell breaks, no heading or list marker at its start.
     */
    public static String markdownText(String text) {
        if (text == null) return "";
        var out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            var c = text.charAt(i);
            if (c == '\r' || c == '\n' || c == '\u2028' || c == '\u2029') { out.append(' '); continue; }
            if ("\\`[]<>|".indexOf(c) >= 0 || (out.isEmpty() && "#+-*>=".indexOf(c) >= 0)) out.append('\\');
            out.append(Character.isISOControl(c) ? ' ' : c);
        }
        return out.toString();
    }

    /** Text in a shell script: inside single quotes, which nothing ends but a single quote. */
    public static String shellWord(String text) {
        if (text == null) return "''";
        return "'" + text.replace("\r", " ").replace("\n", " ").replace("'", "'\\''") + "'";
    }

    /** The helpers as FreeMarker shared variables: {@code ${javaComment(rule.description)}}, {@code "${jstr(label)}"}. */
    public static Map<String, Object> sharedVariables() {
        return Map.of(
                "javaComment", (TemplateMethodModelEx) args -> javaComment(argument("javaComment", args)),
                "jstr", (TemplateMethodModelEx) args -> javaString(argument("jstr", args)),
                "yamlString", (TemplateMethodModelEx) args -> yamlString(argument("yamlString", args)),
                "sqlComment", (TemplateMethodModelEx) args -> sqlComment(argument("sqlComment", args)),
                "xmlText", (TemplateMethodModelEx) args -> xmlText(argument("xmlText", args)),
                "markdownText", (TemplateMethodModelEx) args -> markdownText(argument("markdownText", args)),
                "shellWord", (TemplateMethodModelEx) args -> shellWord(argument("shellWord", args)));
    }

    /**
     * The argument as the text the template would have printed: a string as is, a number as
     * {@code ${n}} formats it (the template's number format), anything else as its plain value.
     */
    private static String argument(String helper, List<?> args) throws TemplateModelException {
        if (args.size() != 1) throw new TemplateModelException(helper + " takes one argument");
        var model = (freemarker.template.TemplateModel) args.get(0);
        if (model == null) return null;
        if (model instanceof freemarker.template.TemplateScalarModel scalar) return scalar.getAsString();
        if (model instanceof freemarker.template.TemplateNumberModel number) {
            var env = freemarker.core.Environment.getCurrentEnvironment();
            if (env != null) {
                try {
                    return env.getTemplateNumberFormat().formatToPlainText(number);
                } catch (freemarker.core.TemplateValueFormatException e) {
                    throw new TemplateModelException(e);
                }
            }
        }
        var value = DeepUnwrap.unwrap(model);
        return value == null ? null : String.valueOf(value);
    }
}
