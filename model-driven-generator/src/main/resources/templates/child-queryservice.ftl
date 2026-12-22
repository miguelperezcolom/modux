<#assign pkg = project.packageName + "." + module.name?lower_case?replace("[^a-z0-9]","",'r')>
package ${pkg}.application.query;

import ${pkg}.application.query.dto.${child.name}Dto;
import java.util.List;

/**
 * Reads the rows of ${aggregate.name}'s «${child.field}» collection straight from their table: those
 * of one ${aggregate.name}, or those of every ${aggregate.name} by a column (a date range, a code…).
 */
public interface ${child.name}QueryService {

    /** The rows of one ${aggregate.name}, in their order. */
    List<${child.name}Dto> findByParent(String parentId);
<#list child.columns as c>

<#if c.range>
    /** The rows whose ${c.name} falls between both values (inclusive), across every ${aggregate.name}. */
    List<${child.name}Dto> findBy${c.name?cap_first}Between(${c.javaType} from, ${c.javaType} to);

    /** The rows of one ${aggregate.name} whose ${c.name} falls between both values (inclusive). */
    List<${child.name}Dto> findByParentAnd${c.name?cap_first}Between(String parentId, ${c.javaType} from, ${c.javaType} to);
<#else>
    /** The rows with that ${c.name}, across every ${aggregate.name}. */
    List<${child.name}Dto> findBy${c.name?cap_first}(${c.javaType} ${c.name});
</#if>
</#list>
}
