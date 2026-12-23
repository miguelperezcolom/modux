<#assign operationName = operation.name>
<#assign withInput = operationInput?? && operationInput.fields?has_content>
<#assign withBody = (executable!false) && !(flowChange!false)>
<#-- The body the model says: real control flow; what it does not say is a hook, a method below. -->
<#macro exec steps indent>
<#list steps as s>
<#if s.render == "precondition">
${indent}if (!(${s.java})) throw ${project.packageName}.application.BusinessRuleException.conflict("${s.message}");
<#elseif s.render == "if">
${indent}if (${s.java}) {
<@exec steps=(s.then![]) indent=indent + "    "/>
<#if s.elseBranch??>
${indent}} else {
<@exec steps=s.elseBranch indent=indent + "    "/>
</#if>
${indent}}
<#elseif s.render == "foreach">
${indent}for (var ${s.itemVar} : ${s.java}) {
<@exec steps=(s.body![]) indent=indent + "    "/>
${indent}}
<#else>
${indent}${s.java}
</#if>
</#list>
</#macro>
<#function jtype f>
<#if f.basicType?? && f.basicType>
<#if f.type == "integer"><#return "Integer">
<#elseif f.type == "number" || f.type == "money"><#return "java.math.BigDecimal">
<#elseif f.type == "bool"><#return "Boolean">
<#elseif f.type == "date"><#return "java.time.LocalDate">
<#elseif f.type == "time"><#return "java.time.LocalTime">
<#elseif f.type == "dateTime"><#return "java.time.LocalDateTime">
<#else><#return "String"></#if>
</#if>
<#return "String">
</#function>
package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case};

<#if operation.intent?? && operation.intent?has_content>
/** ${operation.intent} */
</#if>
<#if !withBody>
@FunctionalInterface
</#if>
public interface ${operationName?cap_first}${aggregate.name}Operation {

<#if operationInput?? && operationInput.fields?has_content>
    /** What the operation needs to do its job (model «${operationInput.name}»). */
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

    /** <#if h.what??>${h.what}<#else>A step the model names and does not describe</#if>. Written by hand, in the custom module. */
    default ${h.returnType} ${h.name}(${aggregate.name}OperationContext context<#if withInput>, Input input</#if><#list h.params as p>, Object ${p}</#list>) {
        throw new UnsupportedOperationException("${h.name}");
    }
</#list>
</#if>

}
