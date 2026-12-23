<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
package ${project.packageName}.application;

/**
 * A business rule said no. Throw it from the custom zone (invariants, use-case steps): the service
 * answers with the matching HTTP status and this message, and the transaction rolls back. On a
 * screen the user reads this same message, which is why it is user-facing for Mateu.
 */
public class BusinessRuleException extends io.mateu.uidl.UserFacingException {

    public enum Kind { INVALID, NOT_FOUND, CONFLICT, FORBIDDEN }

    private final Kind kind;

    private BusinessRuleException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    /** The request itself is wrong (400). */
    public static BusinessRuleException invalid(String message) {
        return new BusinessRuleException(Kind.INVALID, message);
    }

    /** What it refers to does not exist (404). */
    public static BusinessRuleException notFound(String message) {
        return new BusinessRuleException(Kind.NOT_FOUND, message);
    }

    /** The current state does not allow it (409). */
    public static BusinessRuleException conflict(String message) {
        return new BusinessRuleException(Kind.CONFLICT, message);
    }

    /** Whoever asks may not do it (403). */
    public static BusinessRuleException forbidden(String message) {
        return new BusinessRuleException(Kind.FORBIDDEN, message);
    }

    /** The value of an enumeration a text names, or null without one. Any other text is wrong (400). */
    public static <E extends Enum<E>> E oneOf(Class<E> type, String field, Object value) {
        if (value == null || value.toString().isBlank()) return null;
        for (E one : type.getEnumConstants()) {
            if (one.name().equals(value.toString())) return one;
        }
        throw invalid("«" + value + "» <#if uiEs>no es un valor de<#else>is not a value of</#if> " + field + ": " + java.util.Arrays.toString(type.getEnumConstants()));
    }

    public Kind kind() {
        return kind;
    }
}
