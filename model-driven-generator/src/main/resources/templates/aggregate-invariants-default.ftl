<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
<#assign modpkg = project.packageName + "." + module.name?lower_case?replace("[^a-z0-9]","",'r')>
package ${project.packageName}.custom;

import ${modpkg}.domain.aggregates.${aggregate.name?lower_case}.${aggregate.name}Context;
import ${modpkg}.domain.aggregates.${aggregate.name?lower_case}.${aggregate.name}Invariants;
import org.springframework.stereotype.Component;

/**
 * Developer-owned implementation of the {@link ${javaComment(aggregate.name)}Invariants} hook. Scaffolded once by
 * Modux and never overwritten — put the business rules here.
<#list pendingInvariants as inv>
 *
 * <p>Invariant «${javaComment(inv.name)}»:
 * <ul><li>${javaComment(inv.text?html)}<#if inv.message?has_content> — rejected with «${javaComment(inv.message?html)}»</#if></li></ul>
</#list>
 */
@Component
public class Default${aggregate.name}Invariants implements ${aggregate.name}Invariants {

    /**
<#if pendingInvariants?has_content>
     * <#if uiEs>Pendiente de implementar<#else>Not implemented yet</#if>: the invariants of ${javaComment(aggregate.name)} listed above. Reject<#else>
     * The aggregate itself checks the invariants of the model; here go the ones it cannot say. Reject</#if> an invalid
     * state with BusinessRuleException.invalid("why") or .conflict("why") (they answer 400/409 with
     * that message); read the state via context.${javaComment(aggregate.name?uncap_first)}(), and inject the
     * repositories or query services you need (a uniqueness rule reads the others).
     */
    @Override
    public void check(${aggregate.name}Context context) {
    }
}
