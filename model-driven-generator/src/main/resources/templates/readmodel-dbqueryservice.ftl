package ${project.packageName}.${module.slug}.infra.out.persistence;
<#assign declaresId = model?? && (model.fields![])?filter(f -> f.name == "id")?has_content>
<#function selectColumns fields>
  <#assign cols = "">
  <#list fields as f>
    <#assign cols = cols + f.columnName>
    <#if f?has_next>
      <#assign cols = cols + ", ">
    </#if>
  </#list>
  <#return cols>
</#function>

import ${project.packageName}.${module.slug}.application.query.${className}QueryService;
import ${project.packageName}.${module.slug}.application.query.readmodel.${className};
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
<#assign scopedRows = scopeField??>
<#macro scopeFilter><#if scopedRows>.filter(row -> scopes<#if localPermissions>.reading(<#list readKeys as key>"${jstr(key)}"<#sep>, </#sep></#list>)</#if>.canSee(row.${scopeField}()))</#if></#macro>
<#macro scopeDependency><#if scopedRows>
    /** Only the rows of the scope the caller works in (its ${scopeField}). */
    final ${project.packageName}.${module.slug}.application.out.ScopeContext scopes;
</#if></#macro>
<#macro searchConstants><#list searches![] as s>
    private static final TextSearch ${s.method?upper_case} = new TextSearch("${s.language}",
            "${s.document}",
            <#list s.fields as f>new TextSearch.Field("${f.column}", ${f.weight})<#sep>, </#sep></#list>);
</#list></#macro>
<#if dataAccess == "JPA">

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ${className}DBQueryService implements ${className}QueryService {

<@searchConstants/>
    final ${className}EntityRepository repository;
<#if (searches![])?has_content>
    final org.springframework.jdbc.core.JdbcTemplate jdbc;
</#if>
<@scopeDependency/>

    @Override
    public Optional<${className}> getById(String id) {
        return repository.findById(id).map(this::toDto)<@scopeFilter/>;
    }

    @Override
    public List<${className}> findAll() {
        return repository.findAll().stream().map(this::toDto)<@scopeFilter/>.toList();
    }
<#list searches![] as s>

    @Override
    public List<${className}> ${s.method}(String text) {
        if (text == null || text.isBlank()) return findAll();
        var match = ${s.method?upper_case}.match(jdbc, text);
        var params = new java.util.ArrayList<>(match.whereParams());
        params.addAll(match.orderParams());
        var ids = jdbc.queryForList("SELECT id FROM ${tableName} WHERE " + match.where() + " ORDER BY " + match.orderBy(),
                String.class, params.toArray());
        var rows = new java.util.HashMap<String, ${className}Entity>();
        repository.findAllById(ids).forEach(e -> rows.put(e.getId(), e));
        return ids.stream().map(rows::get).filter(java.util.Objects::nonNull).map(this::toDto)<@scopeFilter/>.toList();
    }
</#list>

    private ${className} toDto(${className}Entity entity) {
        return new ${className}(<#if !declaresId>entity.getId()<#if model?? && model.fields?has_content>,</#if></#if><#if model?? && model.fields?has_content>
<#list model.fields as field>
    <#if field.basicType>
                entity.get${field.name?cap_first}()<#sep>,</#sep>
    <#else>
                entity.get${field.name?cap_first}Id()<#sep>,</#sep>
    </#if>
</#list>
</#if>);
    }
}
<#else>

import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** Read side of the ${javaComment(className)} read model over plain JDBC (writes stay JPA in the projection). */
@Service
@RequiredArgsConstructor
public class ${className}DBQueryService implements ${className}QueryService {

<@searchConstants/>
    final JdbcTemplate jdbc;
<@scopeDependency/>

    @Override
    public Optional<${className}> getById(String id) {
        var rows = jdbc.query("SELECT <#if !declaresId>id, </#if>${jstr(selectColumns(jdbcFields![]))} FROM ${jstr(tableName)} WHERE id = ?",
                (rs, n) -> toDto(rs), id);
        return rows.stream()<@scopeFilter/>.findFirst();
    }

    @Override
    public List<${className}> findAll() {
        return jdbc.query("SELECT <#if !declaresId>id, </#if>${jstr(selectColumns(jdbcFields![]))} FROM ${jstr(tableName)}", (rs, n) -> toDto(rs))<#if scopedRows>
                .stream()<@scopeFilter/>.toList()</#if>;
    }
<#list searches![] as s>

    @Override
    public List<${className}> ${s.method}(String text) {
        if (text == null || text.isBlank()) return findAll();
        var match = ${s.method?upper_case}.match(jdbc, text);
        var params = new java.util.ArrayList<>(match.whereParams());
        params.addAll(match.orderParams());
        return jdbc.query("SELECT <#if !declaresId>id, </#if>${selectColumns(jdbcFields![])} FROM ${tableName} WHERE " + match.where()
                + " ORDER BY " + match.orderBy(), (rs, n) -> toDto(rs), params.toArray())<#if scopedRows>
                .stream()<@scopeFilter/>.toList()</#if>;
    }
</#list>

    private ${className} toDto(ResultSet rs) throws SQLException {
        return new ${className}(<#if !declaresId>rs.getString("id")<#if jdbcFields?? && jdbcFields?has_content>,</#if></#if><#if jdbcFields?? && jdbcFields?has_content>
<#list jdbcFields as field>
    <#if field.basicType>
        <#if field.primitiveType == "integer">
                rs.getObject("${jstr(field.columnName)}", Integer.class)<#sep>,</#sep>
        <#elseif field.primitiveType == "decimal">
                rs.getBigDecimal("${jstr(field.columnName)}")<#sep>,</#sep>
        <#elseif field.primitiveType == "bool">
                rs.getObject("${jstr(field.columnName)}", Boolean.class)<#sep>,</#sep>
        <#elseif field.primitiveType == "date">
                rs.getObject("${jstr(field.columnName)}", java.time.LocalDate.class)<#sep>,</#sep>
        <#elseif field.primitiveType == "time">
                rs.getObject("${jstr(field.columnName)}", java.time.LocalTime.class)<#sep>,</#sep>
        <#elseif field.primitiveType == "datetime">
                rs.getObject("${jstr(field.columnName)}", java.time.LocalDateTime.class)<#sep>,</#sep>
        <#else>
                rs.getString("${jstr(field.columnName)}")<#sep>,</#sep>
        </#if>
    <#else>
                rs.getString("${jstr(field.columnName)}")<#sep>,</#sep>
    </#if>
</#list>
</#if>);
    }
}
</#if>
