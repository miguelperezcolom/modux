package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.infra.out.persistence;
<#assign safeFields = aggregate.fields?filter(f -> f.name != "id")>
<#-- a child collection has no column: its rows live in their own table -->
<#assign columnFields = safeFields?filter(f -> !(f.children!false))>
<#assign childFields = safeFields?filter(f -> f.children!false)>
<#assign visibleFields = safeFields?filter(f -> f.searchable || f.visible)>
<#assign enumPackage = project.packageName + "." + module.name?lower_case?replace("[^a-z0-9]","",'r') + ".domain.aggregates." + aggregate.name?lower_case + ".vo.">
<#assign rowEnums = visibleFields?filter(f -> (f.isEnum!false) && f.type != "Entity")>
<#-- what names a row: its first text of its own, and only failing that the id of something else -->
<#assign ownTexts = safeFields?filter(f -> f.type == "Wrapper" && (f.primitiveType == "string" || f.primitiveType == "email" || f.primitiveType == "url"))>
<#assign firstStringField = ownTexts?filter(f -> !(rowLookups!{})[f.name]??)?first!(ownTexts?first!"")>
<#-- a code or a number says little to whoever chooses: when there is a name too, both are shown -->
<#assign nameWords = ["name", "nombre", "title", "titulo"]>
<#assign nameField = "">
<#if firstStringField?is_hash && !nameWords?seq_contains(firstStringField.name?lower_case)>
    <#assign nameField = ownTexts?filter(f -> nameWords?seq_contains(f.name?lower_case) && !f.seenKey??)?first!"">
</#if>
<#-- the listing search matches any text column (a status, a name…), not just the first one -->
<#assign searchFields = safeFields?filter(f -> f.type == "Wrapper" && (f.primitiveType == "string" || f.primitiveType == "email" || f.primitiveType == "url"))>
<#function selectColumns fields>
  <#assign cols = "">
  <#list fields as f>
    <#assign cols = cols + ', ' + f.columnName>
  </#list>
  <#return cols>
</#function>
<#-- fields that ask for a permission of their own: the value stays here for whoever does not have it where the row is -->
<#assign guardedFields = columnFields?filter(f -> f.seenKey??)>
<#assign scopeColumn = "">
<#if guardedFields?has_content && aggregate.scope??><#assign scopeColumn = ", " + aggregate.scope.column + " AS modux_row_scope"></#if>
<#assign namingFields = columnFields?filter(f -> !f.seenKey??)>
<#assign filterFields = aggregate.fields?filter(f -> f.name != "id" && (f.isEnum!false) && f.type != "Entity" && !(f.children!false))>
<#assign versionColumn = (aggregate.versioned!false)?then(", row_version", "")>

import io.mateu.uidl.data.ListingData;
import io.mateu.uidl.data.Page;
import io.mateu.uidl.data.Pageable;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.query.${aggregate.name}QueryService;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.query.dto.${aggregate.name}Dto;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.query.dto.${aggregate.name}Row;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
<#assign guarded = aggregate.guarded!false>
<#-- an access policy is a Java predicate over the row: those listings read the rows through JPA -->
<#assign jpaReads = dataAccess == "JPA" || (aggregate.accessPolicies![])?has_content>
<#macro seen field from><#if field.seenKey??>sees("${jstr(field.seenKey)}", <#if !aggregate.scope??>null<#elseif from == "rs">rs.getString("modux_row_scope")<#else>entity.scope()</#if>) ? <#nested> : null<#else><#nested></#if></#macro>
<#macro seesMethod><#if guardedFields?has_content>

    /** Whether the caller has the permission a field asks for in the scope of its row, not just somewhere. */
    private static boolean sees(String permission, String scope) {
        return ${project.packageName}.application.Forbidden.allowsIn(permission, scope == null ? null : "<#if (aggregate.scope.grantType)?has_content>${jstr(aggregate.scope.grantType)}:</#if>" + scope);
    }
</#if></#macro>
<#macro searchConstant><#if search??><#assign s = search>
    private static final TextSearch SEARCH = new TextSearch("${s.language}",
            "${s.document}",
            <#list s.fields as f>new TextSearch.Field("${f.column}", ${f.weight})<#sep>, </#sep></#list>);

</#if></#macro>
<#if jpaReads>

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ${aggregate.name}DBQueryService implements ${aggregate.name}QueryService {

<@searchConstant/>    final ${aggregate.name}EntityRepository repository;
<#if search??>
    final org.springframework.jdbc.core.JdbcTemplate jdbc;
</#if>
<#if guarded>
    /** Which rows the caller may see (its scope, the access policies). */
    final ${aggregate.name}Access access;
</#if>
<#assign rowMethod>
    private ${aggregate.name}Row toRow(${aggregate.name}Entity entity) {
        return new ${aggregate.name}Row(
                entity.getId().toString()<#if visibleFields?has_content>,</#if>
<#list visibleFields as field>
    <#if field.type == "Entity">
                <@seen field "entity">entity.get${field.name?cap_first}Id()</@seen><#sep>,</#sep>
    <#elseif field.isEnum!false>
                <@seen field "entity">enumOf(${enumPackage}${field.name?cap_first}.class, entity.get${field.name?cap_first}())</@seen><#sep>,</#sep>
    <#elseif (rowLookups!{})[field.name]??>
                <@seen field "entity">label(${field.name}Labels, entity.get${field.name?cap_first}()<#list (rowLookupRoles!{})[field.name]![] as role>, "${jstr(role)}"</#list>)</@seen><#sep>,</#sep>
    <#elseif field.type == "Wrapper" && field.primitiveType == "decimal">
                <@seen field "entity">decimal(entity.get${field.name?cap_first}(), ${(field.money!false)?c})</@seen><#sep>,</#sep>
    <#else>
                <@seen field "entity"><#if (field.primitiveType!"") == "string">entity.get${field.name?cap_first}()<#else>entity.get${field.name?cap_first}() != null ? entity.get${field.name?cap_first}().toString() : null</#if></@seen><#sep>,</#sep>
    </#if>
</#list>
        );
    }
</#assign>
<#list (rowLookups!{})?keys as f>
<#if rowMethod?contains("(" + f + "Labels")>
    /** {@code ${javaComment(f)}} names another aggregate: the listing shows its label (lazy, so two listings can reference each other). */
    final org.springframework.beans.factory.ObjectProvider<${rowLookups[f]}> ${f}Labels;
</#if>
</#list>

    @Override
    public String getLabel(String id) {
        return repository.findById(Long.valueOf(id))<#if guarded>.filter(access::visible)</#if>
<#if firstStringField?is_hash>
                .map(e -> <#if nameField?is_hash>both(e.get${firstStringField.name?cap_first}(), e.get${nameField.name?cap_first}())<#else>e.get${firstStringField.name?cap_first}()</#if>)
<#elseif namingFields?has_content>
                .map(e -> String.valueOf(e.get${namingFields?first.name?cap_first}()))
<#else>
                .map(e -> e.getId().toString())
</#if>
                .orElse("Unknown");
    }
<#if nameField?is_hash>

    /** Its code and its name, as people tell one from another. */
    private static String both(String code, String name) {
        return code == null || code.isBlank() ? name : name == null || name.isBlank() ? code : code + " · " + name;
    }
</#if>

    @Override
    public Optional<${aggregate.name}Dto> getById(String id) {
        return repository.findById(Long.valueOf(id))<#if guarded>.filter(access::visible)</#if>.map(this::toDto);
    }

    private ${aggregate.name}Dto toDto(${aggregate.name}Entity entity) {
        return new ${aggregate.name}Dto(
                entity.getId().toString()<#if safeFields?has_content>,</#if>
<#list safeFields as field>
    <#if field.type == "ValueObject">
                <@seen field "entity">entity.get${field.name?cap_first}()</@seen><#sep>,</#sep>
    <#elseif field.type == "Entity">
                <@seen field "entity">entity.get${field.name?cap_first}Id()</@seen><#sep>,</#sep>
    <#elseif field.children!false>
                <@seen field "entity">${field.childClass}.toJson(entity.get${field.name?cap_first}())</@seen><#sep>,</#sep>
    <#else>
        <#-- Pass native type directly — Dto has the correct type already -->
                <@seen field "entity">entity.get${field.name?cap_first}()</@seen><#sep>,</#sep>
    </#if>
</#list><#if aggregate.versioned!false>,
                entity.getVersion()</#if>
        );
    }

<#if rowMethod?contains(" label(")>
    /** The label of the aggregate a reference names, or the id itself when it cannot be found or may not be read. */
    private static String label(org.springframework.beans.factory.ObjectProvider<? extends ${project.packageName}.application.query.QueryService<?, ?, ?>> labels, Object id, String... roles) {
        return ${project.packageName}.application.RowNames.nameOf(id, key -> labels.getObject().getLabel(key), roles);
    }
</#if>

<#if rowMethod?contains(" decimal(")>
    /** A decimal as people read it: money with two decimals, anything else without trailing zeros. */
    private static String decimal(java.math.BigDecimal value, boolean money) {
        if (value == null) return null;
        return money ? value.setScale(2, java.math.RoundingMode.HALF_EVEN).toPlainString()
                : value.stripTrailingZeros().toPlainString();
    }
</#if>
<#if rowEnums?has_content>

    /**
     * The enum constant a column holds, so the listing shows it with the same label as the detail
     * view (Mateu labels enum columns); null when the column holds no known constant.
     */
    private static <E extends Enum<E>> E enumOf(Class<E> type, Object value) {
        if (value == null) return null;
        try {
            return Enum.valueOf(type, value.toString());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
</#if>

${rowMethod}<@seesMethod/>
    @Override
    public ListingData<${aggregate.name}Row> findAll(String searchText, Object filters, Pageable pageable) {
<#if search??>
        var allEntities = searchText == null || searchText.isBlank() ? repository.findAll() : found(searchText);
<#else>
        var allEntities = repository.findAll();
</#if>
        var filtered = allEntities.stream()
<#if guarded>
                .filter(access::visible)
</#if>
<#if filterFields?has_content>
                .filter(e -> !(filters instanceof ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.query.dto.${aggregate.name}Filters f) || (<#list filterFields as f>(f.${f.name} == null || f.${f.name}.isEmpty() || f.${f.name}.stream().anyMatch(v -> v.name().equals(String.valueOf(e.get${f.name?cap_first}()))))<#sep> && </#sep></#list>))
</#if>
<#if !search??>
                .filter(e -> searchText == null || searchText.isBlank() || matchesSearch(e, searchText))
</#if>
                .toList();
        var total = filtered.size();
        var paged = filtered.stream()
                .skip((long) pageable.page() * pageable.size())
                .limit(pageable.size())
                .map(this::toRow)
                .toList();
        return new ListingData<>(new Page<>(
                searchText,
                pageable.size(),
                pageable.page(),
                total,
                paged
        ));
    }

<#if search??>
    /** The rows where every word of the text is, the best matches first. */
    private java.util.List<${aggregate.name}Entity> found(String text) {
        var match = SEARCH.match(jdbc, text);
        var params = new java.util.ArrayList<>(match.whereParams());
        params.addAll(match.orderParams());
        var ids = jdbc.queryForList("SELECT id FROM ${aggregate.tableName} WHERE " + match.where() + " ORDER BY " + match.orderBy(),
                Long.class, params.toArray());
        var rows = new java.util.HashMap<Long, ${aggregate.name}Entity>();
        repository.findAllById(ids).forEach(e -> rows.put(e.getId(), e));
        return ids.stream().map(rows::get).filter(java.util.Objects::nonNull).toList();
    }
<#else>
    private boolean matchesSearch(${aggregate.name}Entity entity, String searchText) {
        var lower = searchText.toLowerCase(java.util.Locale.ROOT);
        return <#if searchFields?has_content><#list searchFields as f>(entity.get${f.name?cap_first}() != null
                && entity.get${f.name?cap_first}().toLowerCase(java.util.Locale.ROOT).contains(lower))<#sep>
                || </#sep></#list><#else>entity.getId().toString().contains(lower)</#if>;
    }
</#if>

}
<#else>

import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Objects;
import java.util.Optional;

/**
 * Read side over plain JDBC: filtering and pagination happen in SQL — the table is
 * never loaded into memory. The write side stays JPA (see ${javaComment(aggregate.name)}DBRepository).
 */
@Service
@RequiredArgsConstructor
public class ${aggregate.name}DBQueryService implements ${aggregate.name}QueryService {

<@searchConstant/>    final JdbcTemplate jdbc;
<#if guarded>
    /** Which rows the caller may see: its scope, as a condition of the SQL. */
    final ${aggregate.name}Access access;
</#if>
<#list childFields as field>
    final ${field.childClass}Repository ${field.name}Rows;
</#list>
<#assign rowMethod>
    private ${aggregate.name}Row toRow(ResultSet rs) throws SQLException {
        return new ${aggregate.name}Row(
                String.valueOf(rs.getLong("id"))<#if visibleFields?has_content>,</#if>
<#list visibleFields as field>
    <#if field.isEnum!false>
                <@seen field "rs">enumOf(${enumPackage}${field.name?cap_first}.class, rs.getObject("${field.columnName}"))</@seen><#sep>,</#sep>
    <#elseif (rowLookups!{})[field.name]??>
                <@seen field "rs">label(${field.name}Labels, rs.getObject("${field.columnName}")<#list (rowLookupRoles!{})[field.name]![] as role>, "${jstr(role)}"</#list>)</@seen><#sep>,</#sep>
    <#elseif field.type == "Wrapper" && (field.primitiveType == "string" || field.primitiveType == "email" || field.primitiveType == "password" || field.primitiveType == "url" || field.primitiveType == "color" || field.primitiveType == "image" || field.primitiveType == "file" || field.primitiveType == "json")>
                <@seen field "rs">rs.getString("${field.columnName}")</@seen><#sep>,</#sep>
    <#elseif field.type == "Wrapper" && field.primitiveType == "decimal">
                <@seen field "rs">decimal(rs.getBigDecimal("${field.columnName}"), ${(field.money!false)?c})</@seen><#sep>,</#sep>
    <#else>
                <@seen field "rs">Objects.toString(rs.getObject("${field.columnName}"), null)</@seen><#sep>,</#sep>
    </#if>
</#list>
        );
    }
</#assign>
<#list (rowLookups!{})?keys as f>
<#if rowMethod?contains("(" + f + "Labels")>
    /** {@code ${javaComment(f)}} names another aggregate: the listing shows its label (lazy, so two listings can reference each other). */
    final org.springframework.beans.factory.ObjectProvider<${rowLookups[f]}> ${f}Labels;
</#if>
</#list>

    @Override
    public String getLabel(String id) {
<#if guarded>
        var where = new StringBuilder(" WHERE id = ?");
        var params = new ArrayList<Object>(java.util.List.of(Long.valueOf(id)));
        scopeCondition(where, params);
</#if>
        var rows = jdbc.query(
                "SELECT CAST(${jstr(firstStringField?is_hash?then(firstStringField.columnName, (namingFields?has_content)?then(namingFields?first.columnName, "id")))} AS varchar)<#if nameField?is_hash>, ${jstr(nameField.columnName)}</#if> FROM ${jstr(aggregate.tableName)}<#if guarded>" + where<#else> WHERE id = ?"</#if>,
                (rs, n) -> <#if nameField?is_hash>both(rs.getString(1), rs.getString(2))<#else>rs.getString(1)</#if>, <#if guarded>params.toArray()<#else>Long.valueOf(id)</#if>);
        return rows.stream().findFirst().orElse("Unknown");
    }
<#if nameField?is_hash>

    /** Its code and its name, as people tell one from another. */
    private static String both(String code, String name) {
        return code == null || code.isBlank() ? name : name == null || name.isBlank() ? code : code + " · " + name;
    }
</#if>

    @Override
    public Optional<${aggregate.name}Dto> getById(String id) {
<#if guarded>
        var where = new StringBuilder(" WHERE id = ?");
        var params = new ArrayList<Object>(java.util.List.of(Long.valueOf(id)));
        scopeCondition(where, params);
</#if>
        var rows = jdbc.query(
                "SELECT id${jstr(selectColumns(columnFields))}${jstr(versionColumn)}${jstr(scopeColumn)} FROM ${jstr(aggregate.tableName)}<#if guarded>" + where<#else> WHERE id = ?"</#if>,
                (rs, n) -> toDto(rs), <#if guarded>params.toArray()<#else>Long.valueOf(id)</#if>);
        return rows.stream().findFirst();
    }

    private ${aggregate.name}Dto toDto(ResultSet rs) throws SQLException {
        return new ${aggregate.name}Dto(
                String.valueOf(rs.getLong("id"))<#if safeFields?has_content>,</#if>
<#list safeFields as field>
    <#if field.children!false>
                <@seen field "rs">${field.childClass}.toJson(${field.name}Rows.findByParentIdOrderByLineNoAsc(rs.getLong("id")))</@seen><#sep>,</#sep>
    <#elseif field.type == "Wrapper" && field.primitiveType == "integer">
                <@seen field "rs">rs.getObject("${jstr(field.columnName)}", Integer.class)</@seen><#sep>,</#sep>
    <#elseif field.type == "Wrapper" && (field.primitiveType == "decimal" || field.primitiveType == "number" || field.primitiveType == "money")>
                <@seen field "rs">rs.getBigDecimal("${jstr(field.columnName)}")</@seen><#sep>,</#sep>
    <#elseif field.type == "Wrapper" && field.primitiveType == "bool">
                <@seen field "rs">rs.getObject("${jstr(field.columnName)}", Boolean.class)</@seen><#sep>,</#sep>
    <#elseif field.type == "Wrapper" && field.primitiveType == "date">
                <@seen field "rs">rs.getObject("${jstr(field.columnName)}", java.time.LocalDate.class)</@seen><#sep>,</#sep>
    <#elseif field.type == "Wrapper" && field.primitiveType == "time">
                <@seen field "rs">rs.getObject("${jstr(field.columnName)}", java.time.LocalTime.class)</@seen><#sep>,</#sep>
    <#elseif field.type == "Wrapper" && field.primitiveType == "datetime">
                <@seen field "rs">rs.getObject("${jstr(field.columnName)}", java.time.LocalDateTime.class)</@seen><#sep>,</#sep>
    <#else>
                <@seen field "rs">rs.getString("${jstr(field.columnName)}")</@seen><#sep>,</#sep>
    </#if>
</#list><#if aggregate.versioned!false>,
                rs.getObject("row_version", Long.class)</#if>
        );
    }

<#if rowMethod?contains(" label(")>
    /** The label of the aggregate a reference names, or the id itself when it cannot be found or may not be read. */
    private static String label(org.springframework.beans.factory.ObjectProvider<? extends ${project.packageName}.application.query.QueryService<?, ?, ?>> labels, Object id, String... roles) {
        return ${project.packageName}.application.RowNames.nameOf(id, key -> labels.getObject().getLabel(key), roles);
    }
</#if>

<#if rowMethod?contains(" decimal(")>
    /** A decimal as people read it: money with two decimals, anything else without trailing zeros. */
    private static String decimal(java.math.BigDecimal value, boolean money) {
        if (value == null) return null;
        return money ? value.setScale(2, java.math.RoundingMode.HALF_EVEN).toPlainString()
                : value.stripTrailingZeros().toPlainString();
    }
</#if>
<#if rowEnums?has_content>

    /**
     * The enum constant a column holds, so the listing shows it with the same label as the detail
     * view (Mateu labels enum columns); null when the column holds no known constant.
     */
    private static <E extends Enum<E>> E enumOf(Class<E> type, Object value) {
        if (value == null) return null;
        try {
            return Enum.valueOf(type, value.toString());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
</#if>

${rowMethod}<@seesMethod/>
    @Override
    public ListingData<${aggregate.name}Row> findAll(String searchText, Object filters, Pageable pageable) {
        var where = new StringBuilder();
        var params = new ArrayList<Object>();
<#if search??>
        var orderBy = "id";
        var orderParams = java.util.List.<Object>of();
</#if>
        if (searchText != null && !searchText.isBlank()) {
<#if search??>
            var match = SEARCH.match(jdbc, searchText);
            where.append(" WHERE ").append(match.where());
            params.addAll(match.whereParams());
            orderBy = match.orderBy();
            orderParams = match.orderParams();
<#elseif searchFields?has_content>
            where.append(" WHERE (<#list searchFields as f>lower(CAST(${jstr(f.columnName)} AS varchar)) LIKE ?<#sep> OR </#sep></#list>)");
<#list searchFields as f>
            params.add("%" + searchText.toLowerCase(java.util.Locale.ROOT) + "%");
</#list>
<#else>
            where.append(" WHERE lower(CAST(id AS varchar)) LIKE ?");
            params.add("%" + searchText.toLowerCase(java.util.Locale.ROOT) + "%");
</#if>
        }
<#if filterFields?has_content>
<#assign oneFilter = filterFields?size == 1>
        if (filters instanceof ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.query.dto.${aggregate.name}Filters f<#if oneFilter> && f.${filterFields[0].name} != null && !f.${filterFields[0].name}.isEmpty()</#if>) {
<#list filterFields as f>
<#if !oneFilter>
            if (f.${f.name} != null && !f.${f.name}.isEmpty()) {
</#if>
                where.append(where.length() == 0 ? " WHERE " : " AND ").append("${jstr(f.columnName)} IN (")
                        .append(String.join(", ", java.util.Collections.nCopies(f.${f.name}.size(), "?"))).append(")");
                f.${f.name}.forEach(v -> params.add(v.name()));
<#if !oneFilter>
            }
</#if>
</#list>
        }
</#if>
<#if guarded>
        scopeCondition(where, params);
</#if>
        var total = jdbc.queryForObject("SELECT COUNT(*) FROM ${jstr(aggregate.tableName)}" + where,
                Integer.class, params.toArray());
<#if search??>
        params.addAll(orderParams);
</#if>
        params.add(pageable.size());
        params.add((long) pageable.page() * pageable.size());
        var rows = jdbc.query(
                "SELECT id${jstr(selectColumns(visibleFields))}${jstr(scopeColumn)} FROM ${jstr(aggregate.tableName)}" + where + " ORDER BY <#if search??>" + orderBy + "<#else>id</#if> LIMIT ? OFFSET ?",
                (rs, n) -> toRow(rs), params.toArray());
        return new ListingData<>(new Page<>(
                searchText,
                pageable.size(),
                pageable.page(),
                total != null ? total : 0,
                rows
        ));
    }

<#if guarded>

    /**
     * Only the rows of the caller's scope: the one it selected, else every one it is granted (none:
     * no row). The system identity with none selected sees them all.
     */
    private void scopeCondition(StringBuilder where, java.util.List<Object> params) {
        var scopes = access.scopes;
        if (scopes.current() == null && scopes.all()) return;
        var visible = scopes.visible();
        where.append(where.length() == 0 ? " WHERE " : " AND ");
        if (visible.isEmpty()) {
            where.append("1 = 0");
            return;
        }
        where.append("${jstr(aggregate.scope.column)} IN (")
                .append(String.join(", ", java.util.Collections.nCopies(visible.size(), "?"))).append(")");
        params.addAll(visible);
    }
</#if>
}
</#if>
