<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
<#assign modpkg = project.packageName + "." + module.name?lower_case?replace("[^a-z0-9]","",'r')>
<#-- Comment-safe: collapse newlines so a free-text expression never breaks the // line. -->
<#function c s=""><#return ((s!"")?replace("\r"," ")?replace("\n"," "))></#function>
<#-- SCAFFOLD path (legacy free-text bodies): render the desugared steps as an indented outline.
     All lines are // comments, so it always compiles; the developer completes it and removes the throw. -->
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
<#elseif step.type == "SetField">
        //${javaComment(indent)} set ${javaComment(c(step.fieldName)!c(step.name))} = ${javaComment(c(step.value)!"…")}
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

import ${modpkg}.domain.aggregates.${aggregate.name?lower_case}.${operation.name?cap_first}${aggregate.name}Operation;
import ${modpkg}.domain.aggregates.${aggregate.name?lower_case}.${aggregate.name}OperationContext;
import org.springframework.stereotype.Component;

/**
 * Developer-owned implementation of the {@code ${javaComment(operation.name)}} operation of ${javaComment(aggregate.name)}.
 * Scaffolded once by Modux and never overwritten.
<#if executable?? && executable>
 *
 * What it does comes from the model: the steps are in {@link ${operation.name?cap_first}${aggregate.name}Operation#execute},
 * generated every time. <#if executableBody.hooks?has_content>What the model does not say is written here, step by step.<#else>There is nothing to write here; to do it otherwise, override it.</#if>
</#if>
 */
@Component
public class Default${operation.name?cap_first}${aggregate.name}Operation implements ${operation.name?cap_first}${aggregate.name}Operation {

<#assign withInput = operationInput?? && operationInput.fields?has_content>
<#if (executable!false) && !(flowChange!false)>
<#list executableBody.hooks as h>
<#if h.what??>
    /** ${javaComment(h.what)} */
</#if>
    public ${h.returnType} ${h.name}(${aggregate.name}OperationContext context<#if withInput>, ${operation.name?cap_first}${aggregate.name}Operation.Input input</#if><#list h.params as p>, ${p}</#list>) {
        // Tip: `mvn modux:ai-complete` implements this hook from the model.
        throw new UnsupportedOperationException("<#if uiEs>Pendiente de escribir<#else>Not written yet</#if>: ${h.name}<#if h.what??> (${h.what?j_string})</#if>");
    }

</#list>
<#else>
<#if operation.intent?? && operation.intent?has_content>
    /** Intent (from the model): ${javaComment(operation.intent)} */
</#if>
    @Override
    public void execute(${aggregate.name}OperationContext context<#if operationInput?? && operationInput.fields?has_content>, ${operation.name?cap_first}${aggregate.name}Operation.Input input</#if>) {
<#if operation.intent?? && operation.intent?has_content>
        // Intended behaviour: ${javaComment(operation.intent)}
</#if>
<#if flowChange!false>
        // The aggregate moves to the state the input names, checked against the status flow: nothing
        // else is needed here. Add what else changing the status must do (a reason, a timestamp).
<#else>
<#if steps?? && (steps?size > 0)>
        // Modeled body (docs/design/operation-body.md) — implement these steps on `context`,
        // then remove the throw below:
<@outline steps=steps indent=""/>
</#if>
        // Tip: `mvn modux:ai-complete` implements this hook from the model.
        throw new UnsupportedOperationException(
<#if operation.intent?? && operation.intent?has_content>
            "<#if uiEs>Pendiente de implementar la operación «${jstr(operation.name)}» de ${jstr(aggregate.name)}<#else>Operation «${jstr(operation.name)}» of ${jstr(aggregate.name)} is not implemented yet</#if>: ${operation.intent?j_string}");
<#else>
            "<#if uiEs>Pendiente de implementar la operación «${jstr(operation.name)}» de ${jstr(aggregate.name)}<#else>Operation «${jstr(operation.name)}» of ${jstr(aggregate.name)} is not implemented yet</#if>");
</#if>
</#if>
    }
</#if>
}
