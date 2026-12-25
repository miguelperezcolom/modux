package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.out;

import ${project.packageName}.application.out.Repository;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.${aggregate.name};
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.vo.${aggregate.name}Id;

public interface ${aggregate.name}Repository extends Repository<${aggregate.name}, ${aggregate.name}Id> {
<#list (aggregate.naturalKeys![]) as key>

    /** By its natural key «${javaComment(key.name)}» (marked identifier in the model). */
    java.util.Optional<${aggregate.name}> ${key.method}(String ${key.name});
</#list>
<#list (aggregate.uniqueKeyFinders![])?filter(k -> k.declareFinder) as key>

    /** By its unique key (<#list key.fields as f>${javaComment(f.name)}<#sep>, </#sep></#list>): no two ${javaComment(aggregate.name)}s share it. */
    java.util.Optional<${aggregate.name}> ${key.method}(<#list key.fields as f>${f.javaType} ${f.name}<#sep>, </#sep></#list>);
</#list>
<#list (aggregate.rangeQueries![]) as range>

    /** Those whose «${javaComment(range.name)}» shares at least one day with [from, to]; an empty end is open. */
    java.util.List<${aggregate.name}> findOverlapping${range.Name}(java.time.LocalDate from, java.time.LocalDate to);
</#list>
}
