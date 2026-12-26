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
<#local out = []>
<#list field.validations![] as v>
<#if v.type == "NotNull" || ((v.type == "NotEmpty" || v.type == "NotBlank") && !text)>
<#if !out?seq_contains("@jakarta.validation.constraints.NotNull")><#local out = out + ["@jakarta.validation.constraints.NotNull"]></#if>
<#elseif v.type == "NotEmpty" || v.type == "NotBlank">
<#if !out?seq_contains("@jakarta.validation.constraints.NotBlank")><#local out = out + ["@jakarta.validation.constraints.NotBlank"]></#if>
</#if>
</#list>
<#if field.basicType?? && field.basicType><#local out = out + (field.constraints![])></#if>
<#return out?join(" ")?has_content?then(out?join(" ") + " ", "")>
</#function>
public record ${usecase.className}Command(
<#if inputModel?? && inputModel.fields?has_content>
<#list inputModel.fields as field>
<#if field.basicType?? && field.basicType>
    <#assign text = !(["integer", "number", "money", "bool", "date", "time", "dateTime"]?seq_contains(field.type!""))>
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
    Long id
</#if>
) {}
