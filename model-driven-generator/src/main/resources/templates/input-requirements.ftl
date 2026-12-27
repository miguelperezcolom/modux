<#-- The command and its default Mateu form share the Java representation of basic fields. -->
<#function textInput field>
<#return !(["integer", "number", "money", "bool", "date", "time", "dateTime"]?seq_contains(field.type!""))>
</#function>

<#function inputRequirement field text>
<#local required = false>
<#list field.validations![] as validation>
<#if validation.type == "NotBlank" || validation.type == "NotEmpty">
<#if text><#return "NotBlank"></#if>
<#local required = true>
<#elseif validation.type == "NotNull">
<#local required = true>
</#if>
</#list>
<#return required?then("NotNull", "")>
</#function>
