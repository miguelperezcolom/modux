<#assign pkg = project.packageName + "." + module.name?lower_case?replace("[^a-z0-9]","",'r')>
<#-- the rows of a parent out of the caller's reach (its scope, the access policies) are not found -->
<#assign guarded = aggregate.guarded!false>
<#macro inReach><#if guarded>inReach(</#if></#macro><#macro endReach><#if guarded>)</#if></#macro>
package ${pkg}.infra.out.persistence;

import ${pkg}.application.query.${child.name}QueryService;
import ${pkg}.application.query.dto.${child.name}Dto;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ${child.name}DBQueryService implements ${child.name}QueryService {

    final ${child.className}Repository repository;
<#if guarded>
    /** A line is within reach when its ${aggregate.name} is. */
    final ${aggregate.name}EntityRepository parents;
    final ${aggregate.name}Access access;
</#if>

    @Override
    public List<${child.name}Dto> findByParent(String parentId) {
        return <@inReach/>repository.findByParentIdOrderByLineNoAsc(Long.valueOf(parentId))<@endReach/>.stream().map(this::toDto).toList();
    }
<#list child.columns as c>

<#if c.range>
    @Override
    public List<${child.name}Dto> findBy${c.name?cap_first}Between(${c.javaType} from, ${c.javaType} to) {
        return <@inReach/>repository.findBy${c.name?cap_first}BetweenOrderByParentIdAscLineNoAsc(from, to)<@endReach/>.stream().map(this::toDto).toList();
    }

    @Override
    public List<${child.name}Dto> findByParentAnd${c.name?cap_first}Between(String parentId, ${c.javaType} from, ${c.javaType} to) {
        return <@inReach/>repository.findByParentIdAnd${c.name?cap_first}BetweenOrderByLineNoAsc(Long.valueOf(parentId), from, to)<@endReach/>
                .stream().map(this::toDto).toList();
    }
<#else>
    @Override
    public List<${child.name}Dto> findBy${c.name?cap_first}(${c.javaType} ${c.name}) {
        return <@inReach/>repository.findBy${c.name?cap_first}OrderByParentIdAscLineNoAsc(${c.name})<@endReach/>.stream().map(this::toDto).toList();
    }
</#if>
</#list>

<#if guarded>
    /** The rows whose ${aggregate.name} the caller may reach (each parent read once). */
    private List<${child.className}> inReach(List<${child.className}> rows) {
        var ids = rows.stream().map(${child.className}::getParentId).filter(java.util.Objects::nonNull).distinct().toList();
        var reachable = parents.findAllById(ids).stream().filter(access::visible)
                .map(${aggregate.name}Entity::getId).collect(java.util.stream.Collectors.toSet());
        return rows.stream().filter(row -> reachable.contains(row.getParentId())).toList();
    }

</#if>
    private ${child.name}Dto toDto(${child.className} row) {
        return new ${child.name}Dto(
                String.valueOf(row.getId()),
                row.getParentId() != null ? String.valueOf(row.getParentId()) : null,
                row.getLineNo()<#if child.columns?has_content>,</#if>
<#list child.columns as c>
                row.get${c.name?cap_first}()<#sep>,</#sep>
</#list>
        );
    }
}
