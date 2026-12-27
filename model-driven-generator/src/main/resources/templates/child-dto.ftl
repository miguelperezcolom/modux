<#assign pkg = project.packageName + "." + module.name?lower_case?replace("[^a-z0-9]","",'r')>
package ${pkg}.application.query.dto;

/** One row of ${javaComment(aggregate.name)}'s «${javaComment(child.field)}» collection, with the aggregate it belongs to. */
public record ${child.name}Dto(
        String id,
        String parentId,
        Integer lineNo<#if child.columns?has_content>,</#if>
<#list child.columns as c>
        ${c.javaType} ${c.name}<#sep>,</#sep>
</#list>
) {
}
