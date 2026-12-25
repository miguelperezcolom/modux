<#assign operationName = operation.name>
<#assign withInput = operationInput?? && operationInput.fields?has_content>
<#assign withBody = (executable!false) && !(flowChange!false)>
<#include "operation-body-macros.ftl">
package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case};

<#if operation.intent?? && operation.intent?has_content>
/** ${javaComment(operation.intent)} */
</#if>
<#if !withBody>
@FunctionalInterface
</#if>
public interface ${operationName?cap_first}${aggregate.name}Operation {

<#if operationInput?? && operationInput.fields?has_content>
    /** What the operation needs to do its job (model «${javaComment(operationInput.name)}»). */
    record Input(<#list operationInput.fields as f>${jtype(f)} ${f.name}<#if !(f.basicType?? && f.basicType) && !(f.enumId?has_content) && !(f.type?? && f.type == "array") && !(f.holds!false)>Id</#if><#sep>, </#sep></#list>) {}

    /**
     * Changes the aggregate through {@code context}, the only door to its state: the aggregate has
     * no setters, so a rule implemented anywhere else cannot leave it half-changed.
     */
    <#if withBody>default </#if>void execute(${aggregate.name}OperationContext context, Input input)<#if withBody> {
<@exec steps=executableBody.body indent="        "/>
    }<#else>;</#if>
<#else>
    /**
     * Changes the aggregate through {@code context}, the only door to its state: the aggregate has
     * no setters, so a rule implemented anywhere else cannot leave it half-changed.
     */
    <#if withBody>default </#if>void execute(${aggregate.name}OperationContext context)<#if withBody> {
<@exec steps=executableBody.body indent="        "/>
    }<#else>;</#if>
</#if>
<#if withBody>
<#list executableBody.hooks as h>

    /** <#if h.what??>${javaComment(h.what)}<#else>A step the model names and does not describe</#if>. Written by hand, in the custom module. */
    default ${h.returnType} ${h.name}(${aggregate.name}OperationContext context<#if withInput>, Input input</#if><#list h.params as p>, ${p}</#list>) {
        throw new UnsupportedOperationException("${h.name}");
    }
</#list>
</#if>

}
