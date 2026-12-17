package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.out;

import ${project.packageName}.application.out.Repository;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.${aggregate.name};
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.vo.${aggregate.name}Id;

public interface ${aggregate.name}Repository extends Repository<${aggregate.name}, ${aggregate.name}Id> {
<#list (aggregate.naturalKeys![]) as key>

    /** By its natural key «${key.name}» (marked identifier in the model). */
    java.util.Optional<${aggregate.name}> ${key.method}(String ${key.name});
</#list>
}
