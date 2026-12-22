<#assign pkg = project.packageName + "." + module.name?lower_case?replace("[^a-z0-9]","",'r')>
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

    @Override
    public List<${child.name}Dto> findByParent(String parentId) {
        return repository.findByParentIdOrderByLineNoAsc(Long.valueOf(parentId)).stream().map(this::toDto).toList();
    }
<#list child.columns as c>

<#if c.range>
    @Override
    public List<${child.name}Dto> findBy${c.name?cap_first}Between(${c.javaType} from, ${c.javaType} to) {
        return repository.findBy${c.name?cap_first}BetweenOrderByParentIdAscLineNoAsc(from, to).stream().map(this::toDto).toList();
    }

    @Override
    public List<${child.name}Dto> findByParentAnd${c.name?cap_first}Between(String parentId, ${c.javaType} from, ${c.javaType} to) {
        return repository.findByParentIdAnd${c.name?cap_first}BetweenOrderByLineNoAsc(Long.valueOf(parentId), from, to)
                .stream().map(this::toDto).toList();
    }
<#else>
    @Override
    public List<${child.name}Dto> findBy${c.name?cap_first}(${c.javaType} ${c.name}) {
        return repository.findBy${c.name?cap_first}OrderByParentIdAscLineNoAsc(${c.name}).stream().map(this::toDto).toList();
    }
</#if>
</#list>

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
