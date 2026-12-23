<#include "operation-body-macros.ftl">
<#function parameters op extra=[]>
<#local all = (op.participants![])?map(p -> p.type + " " + p.var)>
<#if (op.inputFields![])?has_content><#local all = all + [op.name?cap_first?replace("[^a-zA-Z0-9]","",'r') + "Input input"]></#if>
<#return (all + extra)?join(", ")>
</#function>
package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.services;

/**
 * Domain service ${javaComment(domainService.name)}. A stateless coordinator of the ${javaComment(module.name)} bounded
 * context: it is given the aggregates it works on, and who calls it loads them and saves them. What
 * the model does not say is implemented in the developer-owned {@code Default${javaComment(domainService.name)}}.
 */
public interface ${domainService.name} {
<#list operations as op>
<#assign method = op.name?uncap_first?replace("[^a-zA-Z0-9]","",'r')>
<#if (op.inputFields![])?has_content>

    /** What «${op.name}» needs besides the aggregates. */
    record ${method?cap_first}Input(<#list op.inputFields as f>${jtype(f)} ${f.name}<#if !(f.basicType?? && f.basicType) && !(f.enumId?has_content) && !(f.type?? && f.type == "array") && !(f.holds!false)>Id</#if><#sep>, </#sep></#list>) {}
</#if>

<#if op.intent?? && op.intent?has_content>
    /** ${javaComment(op.intent)} */
</#if>
<#if op.executableBody??>
    default void ${method}(${parameters(op)}) {
<@exec steps=op.executableBody.body indent="        "/>
    }
<#list op.executableBody.hooks as h>

    /** <#if h.what??>${javaComment(h.what)}<#else>A step the model names and does not describe</#if>. Written by hand, in the custom module. */
    default ${h.returnType} ${h.name}(${parameters(op, h.params)}) {
        throw new UnsupportedOperationException("${h.name}");
    }
</#list>
<#else>
    void ${method}(${parameters(op)});
</#if>
</#list>
}
