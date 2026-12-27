<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
package ${project.packageName}.custom;
<#assign ucPackage = project.packageName + "." + module.slug + ".application.usecases." + usecase.name?lower_case?replace("[^a-z0-9]","",'r')>
<#assign customSteps = (usecase.steps![])?filter(s -> s.type == "Custom")>

import ${ucPackage}.${usecase.className}Command;
<#if outputModel??>
import ${ucPackage}.${usecase.className}Result;
</#if>
import ${ucPackage}.${usecase.className}Steps;
<#if usecase.outcome??>
import ${ucPackage}.${usecase.outcome.className};
</#if>
import org.springframework.stereotype.Component;

/**
 * Developer-owned implementation of the custom steps of the ${javaComment(usecase.name)} use case.
 * Scaffolded once by Modux and never overwritten.
 */
@Component
public class Default${usecase.className}Steps implements ${usecase.className}Steps {
<#list customSteps as step>
<#assign returnsResult = outputModel?? && step.id == customSteps?last.id>

<#if step.intent?? && step.intent?has_content>
    /** Intent (from the model): ${javaComment(step.intent)} */
</#if>
    @Override
    public <#if usecase.outcome?? && step.id == customSteps?last.id>${usecase.outcome.className}<#elseif returnsResult>${usecase.className}Result<#else>void</#if> ${step.name?uncap_first?replace("[^a-zA-Z0-9]","",'r')}(${usecase.className}Command command<#list (step.remoteParams![])?filter(r -> r.hasResponse) as r>, ${project.packageName}.${module.slug}.application.out.remote.${r.className}Client.Response ${r.var}</#list>) {
<#if step.intent?? && step.intent?has_content>
        // Intended behaviour: ${javaComment(step.intent)}
<#list step.declared![] as line>
        // ${javaComment(line)}
</#list>
        // Tip: `mvn modux:ai-complete` implements this hook from that intent.
        // Reject with BusinessRuleException.conflict/notFound/invalid("why"): the caller gets that status and message.
        throw new UnsupportedOperationException(
            "<#if uiEs>Pendiente de implementar «${jstr(step.name)}» (${jstr(usecase.name)})<#else>«${jstr(step.name)}» (${jstr(usecase.name)}) is not implemented yet</#if>: ${step.intent?j_string}");
<#else>
        throw new UnsupportedOperationException(
            "<#if uiEs>Pendiente de implementar «${jstr(step.name)}» (${jstr(usecase.name)})<#else>«${jstr(step.name)}» (${jstr(usecase.name)}) is not implemented yet</#if>");
</#if>
    }
</#list>
}
