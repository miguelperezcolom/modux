package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.query.dto;

<#assign enumPackage = project.packageName + "." + module.name?lower_case?replace("[^a-z0-9]","",'r') + ".domain.aggregates." + aggregate.name?lower_case + ".vo.">
<#assign visibleFields = aggregate.fields?filter(f -> (f.searchable || f.visible) && f.name != "id")>
<#assign hasAnnotations = visibleFields?filter(f -> (f.label?? && f.label?has_content) || f.priority??)?has_content>
<#if hasAnnotations>
import io.mateu.uidl.annotations.Label;
import io.mateu.uidl.annotations.Priority;

</#if>
<#-- who may open it: a second line of defence; each read and each use case checks its own roles -->
<#if (aggregate.queryRoles![])?has_content>
@io.mateu.uidl.annotations.EyesOnly(roles = {<#list aggregate.queryRoles as role>"${jstr(role)}"<#sep>, </#sep></#list>})
</#if>
public record ${aggregate.name}Row(
        String id<#if visibleFields?has_content>,</#if>
<#list visibleFields as field>
        <#if (field.primitiveType!"") == "json">@io.mateu.uidl.annotations.HiddenInList </#if><#if field.label?? && field.label?has_content>@Label("${jstr(field.label)}") </#if><#if field.priority??>@Priority(value = ${field.priority}<#if field.identifier!false>, identifier = true</#if>) </#if><#if (field.isEnum!false) && field.type != "Entity">${enumPackage}${field.name?cap_first} ${field.name}<#else>String ${field.name}<#if field.type == "Entity">Id</#if></#if><#sep>,</#sep>
</#list>
) {
}
