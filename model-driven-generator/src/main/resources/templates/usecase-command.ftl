<#include "input-requirements.ftl">
package ${project.packageName}.${module.slug}.application.usecases.${usecase.name?lower_case?replace("[^a-z0-9]","",'r')};
<#assign hasDate = false><#assign hasTime = false><#assign hasDateTime = false><#assign hasBigDecimal = false>
<#if inputModel?? && inputModel.fields?has_content>
<#list inputModel.fields as field>
<#if field.basicType?? && field.basicType>
<#if field.type == "date"><#assign hasDate = true></#if>
<#if field.type == "time"><#assign hasTime = true></#if>
<#if field.type == "dateTime"><#assign hasDateTime = true></#if>
<#if field.type == "number" || field.type == "money"><#assign hasBigDecimal = true></#if>
</#if>
</#list>
</#if>
<#if hasDate>
import java.time.LocalDate;
</#if>
<#if hasTime>
import java.time.LocalTime;
</#if>
<#if hasDateTime>
import java.time.LocalDateTime;
</#if>
<#if hasBigDecimal>
import java.math.BigDecimal;
</#if>

<#-- the model's validations, enforced wherever the command comes in: REST (@Valid) and every other
     entry through the use case (@Validated) answer a missing or malformed field before it runs -->
<#function validations field text>
<#if (usecase.systemInputs!{})[field.name]??><#return ""></#if>
<#local kind = inputRequirement(field, text)>
<#local out = kind?has_content?then(["@jakarta.validation.constraints." + kind], [])>
<#if field.basicType?? && field.basicType><#local out = out + (field.constraints![])></#if>
<#return out?join(" ")?has_content?then(out?join(" ") + " ", "")>
</#function>
public record ${usecase.className}Command(
<#if inputModel?? && inputModel.fields?has_content>
<#list inputModel.fields as field>
<#if field.basicType?? && field.basicType>
    <#assign text = textInput(field)>
    <#if field.type == "integer">
    ${validations(field, text)}Integer ${field.name}<#sep>,</#sep>
    <#elseif field.type == "number" || field.type == "money">
    ${validations(field, text)}BigDecimal ${field.name}<#sep>,</#sep>
    <#elseif field.type == "bool">
    ${validations(field, text)}Boolean ${field.name}<#sep>,</#sep>
    <#elseif field.type == "date">
    ${validations(field, text)}LocalDate ${field.name}<#sep>,</#sep>
    <#elseif field.type == "time">
    ${validations(field, text)}LocalTime ${field.name}<#sep>,</#sep>
    <#elseif field.type == "dateTime">
    ${validations(field, text)}LocalDateTime ${field.name}<#sep>,</#sep>
    <#else>
    ${validations(field, text)}String ${field.name}<#sep>,</#sep>
    </#if>
<#elseif (field.type!"") == "array" || (field.holds!false)>
    /** <#if field.holds!false>A ${field.modelId}, kept as JSON: sent as an object<#else>JSON array of ${javaComment(field.modelId!'?')} items: sent as a list</#if>, or as its text. */
    @tools.jackson.databind.annotation.JsonDeserialize(using = ${project.packageName}.${module.slug}.application.usecases.LenientJsonText.class) ${validations(field, true)}String ${field.name}<#sep>,</#sep>
<#else>
    ${validations(field, true)}String ${field.name}<#if !(field.enumId?has_content)>Id</#if><#sep>,</#sep>
</#if>
</#list>
<#else>
<#-- no declared input: the id of what it reads, when it reads something by it -->
<#assign readsById = (usecase.steps![])?filter(s -> s.type == "ReadAggregate" && !(s.idExpr??) && (s.idField!"") == "id")?has_content>
    ${readsById?then("@jakarta.validation.constraints.NotNull ", "")}Long id
</#if>
) {}
