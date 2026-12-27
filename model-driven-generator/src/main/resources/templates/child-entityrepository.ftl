<#assign pkg = project.packageName + "." + module.name?lower_case?replace("[^a-z0-9]","",'r')>
package ${pkg}.infra.out.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** The rows of ${javaComment(aggregate.name)}'s «${javaComment(child.field)}» collection, by parent and by any column. */
public interface ${child.className}Repository extends JpaRepository<${child.className}, Long> {

    List<${child.className}> findByParentIdOrderByLineNoAsc(Long parentId);
<#list child.columns as c>

<#if c.range>
    List<${child.className}> findBy${c.name?cap_first}BetweenOrderByParentIdAscLineNoAsc(${c.javaType} from, ${c.javaType} to);

    List<${child.className}> findByParentIdAnd${c.name?cap_first}BetweenOrderByLineNoAsc(Long parentId, ${c.javaType} from, ${c.javaType} to);
<#else>
    List<${child.className}> findBy${c.name?cap_first}OrderByParentIdAscLineNoAsc(${c.javaType} ${c.name});
</#if>
</#list>
}
