package ${project.packageName}.${module.slug}.infra.in.rest;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The lists of values of ${module.name}'s code tables: GET /lov/{table} answers its active codes in
 * their sequence<#if codeTables?filter(t -> t.scoped)?has_content> (a scoped table needs ?scopeId=…)</#if>.
 */
@RestController
@RequestMapping("/lov")
@RequiredArgsConstructor
public class ${lovClassName} {

    /** One code of a list of values. */
    public record LovItem(String code, String description) {}

<#list codeTables as t>
    final ${project.packageName}.${module.slug}.infra.out.persistence.${t.name}EntityRepository ${t.name?uncap_first}Rows;
</#list>

    @GetMapping("/{table}")
    public ResponseEntity<List<LovItem>> lov(@PathVariable String table,
                                             @RequestParam(required = false) String scopeId) {
        return switch (table.toLowerCase()) {
<#list codeTables as t>
            case "${t.slug}" -> <#if t.scoped>scopeId == null || scopeId.isBlank()
                    ? ResponseEntity.badRequest().build()
                    : ResponseEntity.ok(${t.name?uncap_first}Rows.findLov(scopeId).stream()
                            .map(e -> new LovItem(e.getCode(), e.getDescription())).toList());<#else>ResponseEntity.ok(${t.name?uncap_first}Rows.findLov().stream()
                    .map(e -> new LovItem(e.getCode(), e.getDescription())).toList());</#if>
</#list>
            default -> ResponseEntity.notFound().build();
        };
    }
}
