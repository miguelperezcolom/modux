<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
<#assign modpkg = project.packageName + "." + module.name?lower_case?replace("[^a-z0-9]","",'r')>
<#function c s=""><#return ((s!"")?replace("\r"," ")?replace("\n"," "))></#function>
<#-- Guided outline of a modeled operation body (all // comments, so it always compiles). -->
<#macro outline steps indent>
<#list steps as step>
<#if step.type == "If">
        //${javaComment(indent)} if (${javaComment(c(step.condition)!uiEs?then("¿condición?", "condition?"))}) {
<#if step.then??><@outline steps=step.then indent=indent + "  "/></#if>
<#if step.elseBranch??>
        //${javaComment(indent)} } else {
<@outline steps=step.elseBranch indent=indent + "  "/>
</#if>
        //${javaComment(indent)} }
<#elseif step.type == "ForEach">
        //${javaComment(indent)} for (${javaComment(c(step.itemVar)!"item")} : ${javaComment(c(step.collection)!uiEs?then("¿colección?", "collection?"))}) {
<#if step.body??><@outline steps=step.body indent=indent + "  "/></#if>
        //${javaComment(indent)} }
<#elseif step.type == "CheckPrecondition">
        //${javaComment(indent)} precondition: ${javaComment(c(step.condition)!c(step.name))}
<#elseif step.type == "PublishDomainEvent">
        //${javaComment(indent)} emit ${javaComment(c(step.name))}
<#elseif step.type == "CallAggregateOperation">
        //${javaComment(indent)} call operation ${javaComment(c(step.name))}
<#elseif step.type == "CallDomainService">
        //${javaComment(indent)} call domain service ${javaComment(c(step.name))}
<#elseif step.type == "Custom">
        //${javaComment(indent)} custom: ${javaComment(c(step.intent)!c(step.name))}
<#else>
        //${javaComment(indent)} ${javaComment(step.type)} ${javaComment(c(step.name))}
</#if>
</#list>
</#macro>
package ${project.packageName}.custom;

import ${modpkg}.domain.services.${domainService.name};
import org.springframework.stereotype.Component;

/**
 * Developer-owned implementation of the ${javaComment(domainService.name)} domain service.
 * Scaffolded once by Modux and never overwritten.
 */
@Component
public class Default${domainService.name} implements ${domainService.name} {
<#function parameters op extra=[]>
<#local all = (op.participants![])?map(p -> p.type + " " + p.var)>
<#if (op.inputFields![])?has_content><#local all = all + [op.name?cap_first?replace("[^a-zA-Z0-9]","",'r') + "Input input"]></#if>
<#return (all + extra)?join(", ")>
</#function>
<#list operations as op>
<#if op.executableBody??>
<#list op.executableBody.hooks as h>

<#if h.what??>
    /** ${javaComment(h.what)} */
</#if>
    @Override
    public ${h.returnType} ${h.name}(${parameters(op, h.params)}) {
        throw new UnsupportedOperationException(
            "<#if uiEs>Pendiente de implementar «${h.name}» de ${domainService.name}<#else>«${h.name}» of ${domainService.name} is not implemented yet</#if>");
    }
</#list>
<#else>

<#if op.intent?? && op.intent?has_content>
    /** Intent (from the model): ${javaComment(op.intent)} */
</#if>
    @Override
    public void ${op.name?uncap_first?replace("[^a-zA-Z0-9]","",'r')}(${parameters(op)}) {
<#if op.intent?? && op.intent?has_content>
        // Intended behaviour: ${javaComment(op.intent)}
</#if>
<#if op.steps?? && (op.steps?size > 0)>
        // Modeled body (docs/design/operation-body.md) — implement these steps, then remove the throw:
<@outline steps=op.steps indent=""/>
</#if>
        throw new UnsupportedOperationException(
            "<#if uiEs>Pendiente de implementar «${jstr(op.name)}» de ${jstr(domainService.name)}<#else>«${jstr(op.name)}» of ${jstr(domainService.name)} is not implemented yet</#if>");
    }
</#if>
</#list>
}
