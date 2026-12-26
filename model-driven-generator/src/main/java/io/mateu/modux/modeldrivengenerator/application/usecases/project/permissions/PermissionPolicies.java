package io.mateu.modux.modeldrivengenerator.application.usecases.project.permissions;

import freemarker.template.TemplateMethodModelEx;
import freemarker.template.utility.DeepUnwrap;
import io.mateu.modux.modeldrivengenerator.application.usecases.project.generatecode.TemplateEscapes;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * How the generated code asks for what an element declares. The same list feeds the screen that hides a
 * button and the use case that refuses to run, so they cannot disagree: role names when the provider's
 * roles count, and permission keys when permissions are managed here.
 *
 * <p>A key is {@code context:permission}, granted in some scope (the rows decide which), or
 * {@code context:permission@*}, granted everywhere: what is asked for where rows have no scope.
 */
public final class PermissionPolicies {

    public static final String EVERYWHERE = "@*";

    /** What nobody has: for what the model exposes without saying who it is for. */
    public static final String NOBODY = "-";

    private PermissionPolicies() {
    }

    /** {@code ${eyesOnly(roles)}}, {@code ${guard(roles, package)}} and {@code localPermissions}, for every template. */
    public static Map<String, Object> templateVariables(boolean local, String administrationApp) {
        return Map.of("localPermissions", local,
                "administrationApp", administrationApp == null ? "" : administrationApp,
                "eyesOnly", (TemplateMethodModelEx) args -> eyesOnly(local, names(args.get(0))),
                "guard", (TemplateMethodModelEx) args -> guard(local, names(args.get(0)), String.valueOf(args.get(1))));
    }

    private static List<String> names(Object argument) throws freemarker.template.TemplateModelException {
        return ((List<?>) DeepUnwrap.unwrap((freemarker.template.TemplateModel) argument)).stream().map(String::valueOf).toList();
    }

    static String eyesOnly(boolean local, List<String> names) {
        return "@io.mateu.uidl.annotations.EyesOnly(" + (local ? "permissions" : "roles") + " = {" + literals(names) + "})";
    }

    static String guard(boolean local, List<String> names, String packageName) {
        if (!local) {
            return "@org.springframework.security.access.prepost.PreAuthorize(\"hasAnyRole("
                    + TemplateEscapes.javaString(names.stream().map(r -> "'" + r + "'").collect(Collectors.joining(", "))) + ")\")\n"
                    + "    @org.springframework.security.authorization.method.HandleAuthorizationDenied(handlerClass = " + packageName + ".application.Forbidden.class)";
        }
        var scoped = names.stream().noneMatch(n -> n.endsWith(EVERYWHERE));
        return "@io.mateu.modux.permissions.RequiresPermission(value = {"
                + literals(names.stream().map(n -> n.endsWith(EVERYWHERE) ? n.substring(0, n.length() - EVERYWHERE.length()) : n).toList())
                + "}" + (scoped ? ", scoped = true" : "") + ")";
    }

    private static String literals(List<String> names) {
        return names.stream().map(TemplateEscapes::javaStringLiteral).collect(Collectors.joining(", "));
    }
}
