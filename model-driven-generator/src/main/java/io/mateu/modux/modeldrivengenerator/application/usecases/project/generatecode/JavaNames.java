package io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode;

import java.util.Set;

/**
 * The Java name of a field whose name is not modux's to choose — an external API's ({@code package},
 * {@code x-rate}). The record component, accessor and parameter use it; the wire keeps the original
 * ({@code @JsonProperty}). A name that already is a valid identifier is returned as is.
 */
public final class JavaNames {

    /** The reserved words — the same as the lint's (ConflictRules.JAVA_KEYWORDS): what it lets through is generated as is. */
    static final Set<String> KEYWORDS = Set.of(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
            "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float",
            "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native",
            "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
            "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void",
            "volatile", "while", "true", "false", "null", "_");

    private JavaNames() {}

    public static String safe(String name) {
        if (name == null || name.isEmpty()) return name;
        var s = name;
        if (!s.matches("[A-Za-z_$][A-Za-z0-9_$]*")) {
            var sb = new StringBuilder();
            var upper = false;
            for (var c : s.toCharArray()) {
                if (Character.isLetterOrDigit(c) || c == '_') {
                    sb.append(upper ? Character.toUpperCase(c) : c);
                    upper = false;
                } else {
                    upper = sb.length() > 0;
                }
            }
            s = sb.isEmpty() ? "field" : sb.toString();
            if (Character.isDigit(s.charAt(0))) s = "_" + s;
        }
        return KEYWORDS.contains(s) ? s + "_" : s;
    }
}
