<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
package ${project.packageName}.application;

import org.aopalliance.intercept.MethodInvocation;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.authorization.method.MethodAuthorizationDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * What a user without the role sees: the screens show a UserFacingException as it is, while
 * Spring's AccessDeniedException reached them as "An unexpected error occurred". The REST API
 * answers 403 (BusinessRuleExceptionHandler).
 */
@Component
public class Forbidden implements MethodAuthorizationDeniedHandler {

    /** A screen that lists something asks this before it reads: whoever has none of these roles is told so. */
    public static void unless(String... roles) {
        var who = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        var allowed = java.util.Arrays.stream(roles).map(role -> "ROLE_" + role).toList();
        if (who == null || who.getAuthorities().stream().noneMatch(a -> allowed.contains(a.getAuthority()))) throw denied();
    }

    @Override
    public Object handleDeniedInvocation(MethodInvocation invocation, AuthorizationResult result) {
        throw denied();
    }

    private static BusinessRuleException denied() {
        return BusinessRuleException.forbidden("<#if uiEs>No tienes permiso para hacer esto.<#else>You are not allowed to do this.</#if>");
    }
}
