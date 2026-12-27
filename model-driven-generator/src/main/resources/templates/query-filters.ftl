<#assign filterFields = aggregate.fields?filter(f -> f.name != "id" && (f.isEnum!false) && f.type != "Entity" && !(f.children!false))>
<#assign filtersType = filterFields?has_content?then(aggregate.name + "Filters", "NoFilters")>
package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.query.dto;

/** What the listing of ${javaComment(aggregate.name)} can be narrowed to: its fields with a closed list of values. Empty: all. */
public class ${aggregate.name}Filters {
<#list filterFields as f>

    public java.util.Set<${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.vo.${f.name?cap_first}> ${f.name} = java.util.Set.of();
</#list>

}
