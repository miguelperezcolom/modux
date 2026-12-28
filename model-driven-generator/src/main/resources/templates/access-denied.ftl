<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
package ${project.packageName}.application;

<#if localPermissions>
import io.mateu.modux.permissions.PermissionCheck;
import org.springframework.security.core.context.SecurityContextHolder;
<#else>
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.authorization.method.MethodAuthorizationDeniedHandler;
import org.springframework.stereotype.Component;
</#if>

<#if localPermissions>
/**
 * What a user without the permission sees: the screens show it as it is, and the REST API answers 403.
 * A permission is {@code context:permission} (granted in some scope: the rows decide which) or
 * {@code context:permission@*} (granted everywhere).
 */
public final class Forbidden {

    private static final PermissionCheck PERMISSIONS = new PermissionCheck();

    private Forbidden() {
    }

    /** A screen that lists something asks this before it reads: whoever has none of these is told so. */
    public static void unless(String... permissions) {
        if (!allows(permissions)) throw denied();
    }

    /** Whether the caller has one of these permissions (a choice list asks this: it shows nothing to anyone else). */
    public static boolean allows(String... permissions) {
        var who = SecurityContextHolder.getContext().getAuthentication();
        return java.util.Arrays.stream(permissions).anyMatch(key -> PERMISSIONS.grants(who, key));
    }

    /** Whether the caller has this permission in this scope ({@code kind:value}), or everywhere; with no scope, only everywhere. */
    public static boolean allowsIn(String permission, String scope) {
        var where = PERMISSIONS.scopes(SecurityContextHolder.getContext().getAuthentication(), permission);
        return where.contains(PermissionCheck.EVERYWHERE) || scope != null && where.contains(scope);
    }

    public static BusinessRuleException denied() {
        return BusinessRuleException.forbidden("<#if uiEs>No tienes permiso para hacer esto.<#else>You are not allowed to do this.</#if>");
    }
}
<#else>
/**
 * What a user without the role sees: the screens show a UserFacingException as it is, while
 * Spring's AccessDeniedException reached them as "An unexpected error occurred". The REST API
 * answers 403 (BusinessRuleExceptionHandler).
 */
@Component
public class Forbidden implements MethodAuthorizationDeniedHandler {

    /** A screen that lists something asks this before it reads: whoever has none of these roles is told so. */
    public static void unless(String... roles) {
        if (!allows(roles)) throw denied();
    }

    /** Whether the signed-in user has one of these roles (a choice list asks this: it shows nothing to anyone else). */
    public static boolean allows(String... roles) {
        var who = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        var allowed = java.util.Arrays.stream(roles).map(role -> "ROLE_" + role).toList();
        return who != null && who.getAuthorities().stream().anyMatch(a -> allowed.contains(a.getAuthority()));
    }

    @Override
    public Object handleDeniedInvocation(MethodInvocation invocation, AuthorizationResult result) {
        throw denied();
    }

    private static BusinessRuleException denied() {
        return BusinessRuleException.forbidden("<#if uiEs>No tienes permiso para hacer esto.<#else>You are not allowed to do this.</#if>");
    }
}
</#if>
