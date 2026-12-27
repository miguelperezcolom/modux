package ${project.packageName}.${module.slug}.infra.in.scheduler;

import ${project.packageName}.${module.slug}.application.usecases.${useCase.slug}.${useCase.className}Command;
import ${project.packageName}.${module.slug}.application.usecases.${useCase.slug}.${useCase.className}UseCase;
<#if !afterBusinessDate>
import org.springframework.scheduling.annotation.Scheduled;
</#if>
import org.springframework.stereotype.Component;
import lombok.RequiredArgsConstructor;

/**
 * Scheduled trigger «${javaComment(trigger.name)}»: runs ${javaComment(useCase.className)} <#if afterBusinessDate>once the business date has moved on and is stored<#else>on its cron (overridable with
 * ${javaComment(trigger.name?upper_case?replace("[^A-Z0-9]","_",'r'))}_CRON)</#if>. A scheduled run carries no input.
<#if perScope>
 * It works in one scope at a time, and what fails in one does not stop the rest.
</#if>
 */
@Component
@RequiredArgsConstructor
public class ${triggerClass} {

<#assign out = project.packageName + "." + module.slug + ".application.out">
<#assign run>useCase.handle(new ${useCase.className}Command(<#if useCase.commandArity gt 0><#list 1..useCase.commandArity as i>null<#sep>, </#sep></#list></#if>))</#assign>
<#if perScope>
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(${triggerClass}.class);

</#if>
    final ${useCase.className}UseCase useCase;
<#if perScope>
    final ${out}.Scopes scopes;
</#if>
<#if perScope && afterBusinessDate>
    final ${out}.BusinessDates dates;
</#if>

<#if afterBusinessDate>
    /** The date is already stored, and this is not part of what stored it: it is not undone with this. */
    @org.springframework.transaction.event.TransactionalEventListener(fallbackExecution = true)
    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public void execute(${out}.BusinessDateRolled rolled) {
<#if perScope>
        if (!${out}.BusinessDates.ALL.equals(rolled.scope())) {
            in(rolled.scope());
            return;
        }
        // the default date: that of every scope without one of its own
        scopes.all().stream().filter(scope -> !dates.hasItsOwn(scope)).forEach(this::in);
<#else>
        asSystem(() -> ${run});
</#if>
    }
<#else>
    @Scheduled(cron = "${r"${"}${jstr(trigger.name?upper_case?replace("[^A-Z0-9]","_",'r'))}_CRON:${jstr(trigger.cronExpression!'0 0 0 * * *')}${jstr("}")}"<#if trigger.timezone?? && trigger.timezone?has_content>, zone = "${jstr(trigger.timezone)}"</#if>)
    public void execute() {
<#if perScope>
        scopes.all().forEach(this::in);
<#else>
        asSystem(() -> ${run});
</#if>
    }
</#if>
<#if perScope>

    /** One run, in that scope. */
    private void in(String scope) {
        try {
            asSystem(scope, () -> ${run});
        } catch (RuntimeException e) {
            LOG.error("${jstr(trigger.name)} failed in {}", scope, e);
        }
    }
</#if>

    /**
     * Nobody is signed in here: the work acts as the system — user «${javaComment(project.systemUser!"sistema")}», role
     * SYSTEM (or SISTEMA: both name it). A use case lets it in by listing that role among its roles
     * (explicit permissions), and its history records «${javaComment(project.systemUser!"sistema")}».
     */
    static void asSystem(<#if perScope>String scope, </#if>Runnable work) {
        var before = org.springframework.security.core.context.SecurityContextHolder.getContext();
        var context = org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
        var system = org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(
                "${jstr(project.systemUser!"sistema")}", null, java.util.List.of(
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_SYSTEM"),
                        new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_SISTEMA")));
<#if perScope>
        system.setDetails(new ${out}.ScopeContext.Only(scope));
</#if>
        context.setAuthentication(system);
        org.springframework.security.core.context.SecurityContextHolder.setContext(context);
        try {
            work.run();
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.setContext(before);
        }
    }
}
