package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.infra.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ${aggregate.name}EntityRepository extends JpaRepository<${aggregate.name}Entity, Long> {
<#list (aggregate.rangeQueries![]) as range>

    /** The rows whose «${javaComment(range.name)}» shares a day with [from, to] (an empty end of a row is open). */
    @org.springframework.data.jpa.repository.Query("select e from ${jstr(aggregate.name)}Entity e where (e.${jstr(range.name)}From is null or e.${jstr(range.name)}From <= :to) and (e.${jstr(range.name)}To is null or e.${jstr(range.name)}To >= :from)")
    java.util.List<${aggregate.name}Entity> findOverlapping${range.Name}(@org.springframework.data.repository.query.Param("from") java.time.LocalDate from,
            @org.springframework.data.repository.query.Param("to") java.time.LocalDate to);
</#list>
<#list (aggregate.naturalKeys![]) as key>

    java.util.Optional<${aggregate.name}Entity> findFirstBy${key.name?cap_first}(String ${key.name});
<#if aggregate.guarded!false>

    /** Every row with that key: the same key may exist in several scopes, the caller sees its own. */
    java.util.List<${aggregate.name}Entity> findAllBy${key.name?cap_first}(String ${key.name});
</#if>
</#list>
<#if aggregate.codeTable??>

    /** The active codes, in their sequence (a row whose «active» was never set counts as active). */
    @org.springframework.data.jpa.repository.Query("select e from ${jstr(aggregate.name)}Entity e where (e.active is null or e.active = true)<#if aggregate.codeTable.scoped> and e.scopeId = :scopeId</#if> order by e.sequence asc nulls last, e.code asc")
    java.util.List<${aggregate.name}Entity> findLov(<#if aggregate.codeTable.scoped>@org.springframework.data.repository.query.Param("scopeId") String scopeId</#if>);
</#if>
<#list (aggregate.uniqueKeyFinders![])?filter(k -> k.declareFinder) as key>

<#if key.perScope>
    /** Every row with that key: each scope may have one, the caller sees its own. */
    java.util.List<${aggregate.name}Entity> ${key.entityMethodAll}(<#list key.fields as f>${f.javaType} ${f.name}<#sep>, </#sep></#list>);
<#else>
    java.util.Optional<${aggregate.name}Entity> ${key.entityMethod}(<#list key.fields as f>${f.javaType} ${f.name}<#sep>, </#sep></#list>);
</#if>
</#list>
}
