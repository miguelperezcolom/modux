package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.infra.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ${aggregate.name}EntityRepository extends JpaRepository<${aggregate.name}Entity, Long> {
<#list (aggregate.naturalKeys![]) as key>

    java.util.Optional<${aggregate.name}Entity> findFirstBy${key.name?cap_first}(String ${key.name});
<#if aggregate.guarded!false>

    /** Every row with that key: the same key may exist in several scopes, the caller sees its own. */
    java.util.List<${aggregate.name}Entity> findAllBy${key.name?cap_first}(String ${key.name});
</#if>
</#list>
<#list (aggregate.uniqueKeyFinders![]) as key>

    java.util.Optional<${aggregate.name}Entity> ${key.entityMethod}(<#list key.fields as f>${f.javaType} ${f.name}<#sep>, </#sep></#list>);
</#list>
}
