package ${dtoPackage};

/** Generated from an OpenAPI schema; transfer object for gateway requests/responses. */
@com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
public record ${dto.className}(
<#if dto.fields?has_content>
<#list dto.fields as f>
        <#if f.wireName??>@com.fasterxml.jackson.annotation.JsonProperty("${f.wireName?j_string}") </#if><#if f.javaType == "String">@tools.jackson.databind.annotation.JsonDeserialize(using = LenientJsonText.class) </#if>${f.javaType} ${f.name}<#sep>,
</#list>
</#if>
) {}
