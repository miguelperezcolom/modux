package io.mateu.modux.modeldrivengenerator.application.usecases.model.lint;

/** The lint's keyword list, for tests in other packages. */
public final class ConflictRulesAccess {
    private ConflictRulesAccess() {}

    public static java.util.Set<String> keywords() {
        return ConflictRules.JAVA_KEYWORDS;
    }
}
