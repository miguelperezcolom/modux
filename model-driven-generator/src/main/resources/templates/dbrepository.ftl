<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.infra.out.persistence;
<#assign safeFields = aggregate.fields?filter(f -> f.name != "id")>
<#-- a child collection has no column: its rows live in their own table -->
<#assign columnFields = safeFields?filter(f -> !(f.children!false))>
<#assign childFields = safeFields?filter(f -> f.children!false)>
<#-- tenancy / access policies: every row read or written passes ${aggregate.name}Access -->
<#assign guarded = aggregate.guarded!false>
<#-- fields that hold a content (a file, an image, a video): checked, attached and released with the row -->
<#assign contentFields = safeFields?filter(f -> f.content??)>
<#assign contentsClass = module.name?lower_case?replace("[^a-z0-9]","",'r')?cap_first + "Contents">
<#assign numbers = aggregate.numbers![]>
<#assign ownEntity = guarded || numbers?has_content || contentFields?has_content || (aggregate.noOverlaps![])?has_content>
<#assign extraScope = aggregate.scope?? && !aggregate.scope.declared>
<#assign scopeCols = extraScope?then(", " + (aggregate.scope.column!""), "")>
<#function selectColumns fields>
  <#assign cols = "">
  <#list fields as f>
    <#assign cols = cols + ', ' + f.columnName>
  </#list>
  <#if aggregate.versioned!false><#assign cols = cols + ', row_version'></#if>
  <#return cols>
</#function>

import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.out.${aggregate.name}Repository;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.${aggregate.name};
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.vo.${aggregate.name}Id;
<#list safeFields as field>
    <#if field.type == "ValueObject">
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.vo.${field.name?cap_first};
    </#if>
</#list>
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
<#if dataAccess != "JPA">
import org.springframework.jdbc.core.JdbcTemplate;
</#if>
<#if dataAccess == "STORED_PROCEDURE">
import com.fasterxml.jackson.databind.ObjectMapper;
</#if>

import java.util.List;
import java.util.Optional;

/**
 * The repository port's adapter. Writes stay JPA (dirty checking, optimistic locking);
 * reads follow the ${javaComment(dataAccess)} strategy:
<#if dataAccess == "JPA">
 * plain JPA repositories.
<#elseif dataAccess == "JDBC">
 * plain JDBC (JdbcTemplate) — no Hibernate session on the read path.
<#else>
 * the generated stored procedure ${javaComment(aggregate.name?lower_case)}_get(bigint) when available
 * (Postgres), falling back to a plain JDBC select when it is not (e.g. local H2).
</#if>
 */
@Service
@RequiredArgsConstructor
public class ${aggregate.name}DBRepository implements ${aggregate.name}Repository {

    final ${aggregate.name}EntityRepository repository;
    final ApplicationEventPublisher domainEvents;
<#if aggregate.kept??>
    /** It is still kept in ${javaComment(aggregate.kept.system)}, until it is turned: see ${aggregate.name}Copy. */
    final ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.infra.out.takeover.TakeoverRegister takeover;
</#if>
<#if guarded>
    /** Which rows the caller may reach (its scope, the access policies). */
    final ${aggregate.name}Access access;
</#if>
<#if contentFields?has_content>
    /** The files its rows hold. */
    final ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.infra.out.content.${contentsClass} contents;
</#if>
<#if numbers?has_content>
    /** The number of each new one, taken in this transaction. */
    final ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.out.Sequences sequences;
</#if>
<#if aggregate.audited!false>
    /** What happens to each row, written down in this transaction. */
    final ${aggregate.name}History history;
</#if>
<#list (aggregate.counters![]) as counter>
    /** Derived counts kept in this transaction (X-21): «${javaComment(counter.projectionName)}». */
    final ${counter.className} ${counter.beanName};
</#list>
<#if stateTopic??>
    final org.springframework.cloud.stream.function.StreamOperations stateStream;
    final com.fasterxml.jackson.databind.ObjectMapper stateMapper;
</#if>
<#if dataAccess != "JPA">
    final JdbcTemplate jdbc;
<#list childFields as field>
    final ${field.childClass}Repository ${field.name}Rows;
</#list>
</#if>
<#if dataAccess == "STORED_PROCEDURE">
    final ObjectMapper mapper;
    /** Set once the proc proves missing/unreadable — avoids paying an exception per read. */
    final java.util.concurrent.atomic.AtomicBoolean procMissing = new java.util.concurrent.atomic.AtomicBoolean(false);
</#if>

<#if dataAccess == "JPA">
    @Override
    public Optional<${aggregate.name}> findById(${aggregate.name}Id id) {
        return repository.findById(id.value())<#if guarded>.filter(access::visible)</#if>.map(this::toDomain);
    }

    @Override
    public List<${aggregate.name}> findAll() {
        return repository.findAll().stream()<#if guarded>.filter(access::visible)</#if>.map(this::toDomain).toList();
    }
<#else>
    @Override
    public Optional<${aggregate.name}> findById(${aggregate.name}Id id) {
        return findEntityById(id.value())<#if guarded>.filter(access::visible)</#if><#if childFields?has_content>.map(this::withChildren)</#if>.map(this::toDomain);
    }

    @Override
    public List<${aggregate.name}> findAll() {
        return jdbc.query("SELECT id${jstr(selectColumns(columnFields))}${jstr(scopeCols)} FROM ${jstr(aggregate.tableName)} ORDER BY id",
                        (rs, n) -> toEntity(rs))
                .stream()<#if guarded>.filter(access::visible)</#if><#if childFields?has_content>.map(this::withChildren)</#if>.map(this::toDomain).toList();
    }
<#if childFields?has_content>

    /** The child collections are read from their own tables, not from the aggregate's row. */
    private ${aggregate.name}Entity withChildren(${aggregate.name}Entity entity) {
<#list childFields as field>
        entity.set${field.name?cap_first}(new java.util.ArrayList<>(${field.name}Rows.findByParentIdOrderByLineNoAsc(entity.getId())));
</#list>
        return entity;
    }
</#if>

    private Optional<${aggregate.name}Entity> findEntityById(Long id) {
<#if dataAccess == "STORED_PROCEDURE">
        if (!procMissing.get()) {
            try {
                var json = jdbc.queryForObject("SELECT ${jstr(aggregate.name?lower_case)}_get(?)::text",
                        String.class, id);
                if (json == null) return Optional.empty();
                return Optional.of(mapper.readValue(json, ${aggregate.name}Entity.class));
            } catch (org.springframework.dao.EmptyResultDataAccessException e) {
                return Optional.empty(); // no aggregate with that id
            } catch (Exception e) {
                // The proc is not there (or unreadable): plain JDBC from now on.
                procMissing.set(true);
            }
        }
</#if>
        var rows = jdbc.query("SELECT id${jstr(selectColumns(columnFields))}${jstr(scopeCols)} FROM ${jstr(aggregate.tableName)} WHERE id = ?",
                (rs, n) -> toEntity(rs), id);
        return rows.stream().findFirst();
    }

    private ${aggregate.name}Entity toEntity(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new ${aggregate.name}Entity(
                rs.getLong("id")<#if safeFields?has_content>,</#if>
<#list safeFields as field>
    <#if field.children!false>
                new java.util.ArrayList<>()<#sep>,</#sep>
    <#elseif field.type == "Wrapper" && field.primitiveType == "integer">
                rs.getObject("${jstr(field.columnName)}", Integer.class)<#sep>,</#sep>
    <#elseif field.type == "Wrapper" && (field.primitiveType == "decimal" || field.primitiveType == "number" || field.primitiveType == "money")>
                rs.getBigDecimal("${jstr(field.columnName)}")<#sep>,</#sep>
    <#elseif field.type == "Wrapper" && field.primitiveType == "bool">
                rs.getObject("${jstr(field.columnName)}", Boolean.class)<#sep>,</#sep>
    <#elseif field.type == "Wrapper" && field.primitiveType == "date">
                rs.getObject("${jstr(field.columnName)}", java.time.LocalDate.class)<#sep>,</#sep>
    <#elseif field.type == "Wrapper" && field.primitiveType == "time">
                rs.getObject("${jstr(field.columnName)}", java.time.LocalTime.class)<#sep>,</#sep>
    <#elseif field.type == "Wrapper" && field.primitiveType == "datetime">
                rs.getObject("${jstr(field.columnName)}", java.time.LocalDateTime.class)<#sep>,</#sep>
    <#else>
                rs.getString("${jstr(field.columnName)}")<#sep>,</#sep>
    </#if>
</#list>
<#if extraScope>
                <#if safeFields?has_content>, </#if>rs.getString("${jstr(aggregate.scope.column)}")
</#if><#if aggregate.versioned!false>,
                rs.getObject("row_version", Long.class)</#if>
        );
    }
</#if>

<#list (aggregate.naturalKeys![]) as key>
    @Override
    public Optional<${aggregate.name}> ${key.method}(String ${key.name}) {
<#if guarded>
        // the same key may exist in several scopes: the caller's own row
        return repository.findAllBy${key.name?cap_first}(${key.name}).stream().filter(access::visible).findFirst().map(this::toDomain);
<#else>
        return repository.findFirstBy${key.name?cap_first}(${key.name}).map(this::toDomain);
</#if>
    }

</#list>
<#list (aggregate.uniqueKeyFinders![])?filter(k -> k.declareFinder) as key>
    @Override
    public Optional<${aggregate.name}> ${key.method}(<#list key.fields as f>${f.javaType} ${f.name}<#sep>, </#sep></#list>) {
<#if key.perScope>
        // each scope may have one with that key: the caller's own
        return repository.${key.entityMethodAll}(<#list key.fields as f>${f.name}<#sep>, </#sep></#list>).stream().filter(access::visible).findFirst().map(this::toDomain);
<#else>
        return repository.${key.entityMethod}(<#list key.fields as f>${f.name}<#sep>, </#sep></#list>).map(this::toDomain);
</#if>
    }

</#list>
    private ${aggregate.name} toDomain(${aggregate.name}Entity entity) {
        return new ${aggregate.name}(
                new ${aggregate.name}Id(entity.getId())<#if safeFields?has_content>,</#if>
<#list safeFields as field>
    <#if field.type == "ValueObject">
        <#if field.isEnum>
                entity.get${field.name?cap_first}() != null ? ${field.name?cap_first}.valueOf(entity.get${field.name?cap_first}()) : null<#sep>,</#sep>
        <#else>
                new ${field.name?cap_first}(entity.get${field.name?cap_first}())<#sep>,</#sep>
        </#if>
    <#elseif field.type == "Entity">
                entity.get${field.name?cap_first}Id()<#sep>,</#sep>
    <#elseif field.children!false>
                ${field.childClass}.toJson(entity.get${field.name?cap_first}())<#sep>,</#sep>
    <#else>
                entity.get${field.name?cap_first}()<#sep>,</#sep>
    </#if>
</#list><#if aggregate.versioned!false>,
                entity.getVersion()</#if>
        );
    }

    private ${aggregate.name}Entity toEntity(${aggregate.name} domain) {
        return new ${aggregate.name}Entity(
                domain.getId() != null ? domain.getId().value() : null<#if safeFields?has_content>,</#if>
<#list safeFields as field>
    <#if field.type == "ValueObject">
        <#if field.isEnum>
                domain.get${field.name?cap_first}() != null ? domain.get${field.name?cap_first}().name() : null<#sep>,</#sep>
        <#else>
                domain.get${field.name?cap_first}() != null ? domain.get${field.name?cap_first}().value() : null<#sep>,</#sep>
        </#if>
    <#elseif field.type == "Entity">
                domain.get${field.name?cap_first}Id()<#sep>,</#sep>
    <#elseif field.children!false>
                ${field.childClass}.fromJson(domain.get${field.name?cap_first}())<#sep>,</#sep>
    <#else>
                domain.get${field.name?cap_first}()<#sep>,</#sep>
    </#if>
</#list>
<#if extraScope>
                <#if safeFields?has_content>, </#if>null
</#if><#if aggregate.versioned!false>,
                domain.getVersion()</#if>
        );
    }

<#list (aggregate.rangeQueries![]) as range>
    @Override
    public List<${aggregate.name}> findOverlapping${range.Name}(java.time.LocalDate from, java.time.LocalDate to) {
        return overlapping${range.Name}(from, to).stream()<#if guarded>.filter(access::visible)</#if><#if dataAccess != "JPA" && childFields?has_content>.map(this::withChildren)</#if>.map(this::toDomain).toList();
    }

    /** An open end reaches as far as a database date goes. */
    private List<${aggregate.name}Entity> overlapping${range.Name}(java.time.LocalDate from, java.time.LocalDate to) {
        return repository.findOverlapping${range.Name}(from != null ? from : java.time.LocalDate.of(1, 1, 1),
                to != null ? to : java.time.LocalDate.of(9999, 12, 31));
    }

</#list>
    @Override
<#if (aggregate.audited!false) || numbers?has_content>
    @org.springframework.transaction.annotation.Transactional
</#if>
    public ${aggregate.name}Id save(${aggregate.name} domain) {
<#if aggregate.kept??>
        takeover.mustBeHere("${aggregate.name}", "${aggregate.kept.system?j_string}");
</#if>
<#if ownEntity>
        var entity = toEntity(domain);
</#if>
<#if guarded>
        // an existing row keeps its scope and must be within reach; a new one gets the caller's
        access.prepare(entity, entity.getId() == null ? null : repository.findById(entity.getId()).orElse(null));
</#if>
<#if numbers?has_content>
        if (entity.getId() == null) {
<#if aggregate.numbersDay??>
            var day = ${aggregate.numbersDay};
</#if>
<#list numbers as number>
<#list number.needs as need>
            if (entity.get${need?cap_first}() == null) {
                throw ${project.packageName}.application.BusinessRuleException.invalid("${need}: <#if uiEs>hace falta para dar número a<#else>needed to number</#if> ${number.name}");
            }
</#list>
<#if number.scoped>
            if (entity.scope() == null) {
                throw ${project.packageName}.application.BusinessRuleException.invalid("${number.name}: <#if uiEs>falta el ámbito en el que se numera<#else>the scope it is numbered in is missing</#if>");
            }
</#if>
            domain.take${number.name?cap_first}(sequences.numbered(${number.series}, n -> ${number.value}));
            entity.set${number.name?cap_first}(domain.get${number.name?cap_first}());
</#list>
<#list aggregate.computedFields![] as c>
            entity.set${c.name?cap_first}(domain.get${c.name?cap_first}());
</#list>
        }
</#if>
<#list contentFields as f>
        // only a file the caller has just uploaded, or the one this row holds already
        entity.set${f.name?cap_first}(contents.check("${f.content.typeId}", "${aggregate.name}", "${f.name}", entity.getId(), entity.get${f.name?cap_first}()));
</#list>
<#list (aggregate.noOverlaps![]) as rule>
        // invariant: no two rows<#list rule.within as w><#if w?is_first> of the same </#if>${javaComment(w.name)}<#sep>, </#list><#if guarded> in the same scope</#if> overlap in ${javaComment(rule.range)}
        if (overlapping${rule.Range}(entity.get${rule.Range}From(), entity.get${rule.Range}To()).stream()
                .anyMatch(other -> !java.util.Objects.equals(other.getId(), entity.getId())<#list rule.within as w>
                        && java.util.Objects.equals(other.get${w.Name}(), entity.get${w.Name}())</#list><#if guarded>
                        && java.util.Objects.equals(other.scope(), entity.scope())</#if>)) {
            throw ${project.packageName}.application.BusinessRuleException.conflict("${jstr(rule.message)}");
        }
</#list>
<#if (aggregate.counters![])?has_content>
        // what the row counted before it changes (its stored state), for the derived counts
        var countedBefore = domain.getId() == null || domain.getId().value() == null ? null : findById(domain.getId()).orElse(null);
</#if>
<#if aggregate.audited!false>
        // what it said until now: read before saving, which overwrites it
        var saidBefore = domain.getId() == null || domain.getId().value() == null ? null
                : repository.findById(domain.getId().value()).map(history::said).orElse(null);
</#if>
<#if dataAccess == "JPA">
        var saved = repository.save(<#if ownEntity>entity<#else>toEntity(domain)</#if>);
<#else>
        // reads go through JDBC, not the persistence context: flush now, so a read later in this
        // same transaction (save, then findById) sees what was just written
        var saved = repository.saveAndFlush(<#if ownEntity>entity<#else>toEntity(domain)</#if>);
</#if>
        var id = new ${aggregate.name}Id(saved.getId());
<#if aggregate.audited!false>
        history.saved(saved, saidBefore);
</#if>
<#list contentFields as f>
        contents.attach("${aggregate.name}", "${f.name}", saved.getId(), <#if aggregate.scope??>saved.scope()<#else>null</#if>, saved.get${f.name?cap_first}());
</#list>
<#list (aggregate.counters![]) as counter>
        ${counter.beanName}.apply(countedBefore, domain);
</#list>
<#if stateTopic??>
        publishState(saved);
</#if>
        // Domain events raised inside the aggregate (AggregateRoot.send) surface as Spring
        // application events on save — in-process policies subscribe with @EventListener.
        domain.popEvents().forEach(domainEvents::publishEvent);
        return id;
    }

    @Override
<#if aggregate.audited!false>
    @org.springframework.transaction.annotation.Transactional
</#if>
    public void deleteAllById(List<${aggregate.name}Id> selectedIds) {
<#if aggregate.kept??>
        takeover.mustBeHere("${aggregate.name}", "${aggregate.kept.system?j_string}");
</#if>
<#if guarded>
        // a row out of the caller's reach is not deleted: the whole request is refused
        repository.findAllById(selectedIds.stream().map(${aggregate.name}Id::value).toList()).forEach(access::checkVisible);
</#if>
<#if (aggregate.counters![])?has_content>
        // what the deleted rows counted goes out of the derived counts
        for (var selected : selectedIds) {
            findById(selected).ifPresent(gone -> {
<#list aggregate.counters as counter>
                ${counter.beanName}.apply(gone, null);
</#list>
            });
        }
</#if>
<#if aggregate.audited!false>
        repository.findAllById(selectedIds.stream().map(${aggregate.name}Id::value).toList()).forEach(history::deleted);
</#if>
        repository.deleteAllById(selectedIds.stream().map(${aggregate.name}Id::value).toList());
<#if contentFields?has_content>
        contents.release("${aggregate.name}", selectedIds.stream().map(${aggregate.name}Id::value).toList());
</#if>
<#if deletedTopic??>
        selectedIds.forEach(selected -> publishDeleted(selected.value()));
</#if>
    }
<#if aggregate.kept??>

    /** Written as it is where it is still kept: no rules, no events, whoever is calling. */
    public ${aggregate.name}Entity keep(${aggregate.name}Entity before, ${aggregate.name}Entity entity) {
<#if (aggregate.counters![])?has_content>
        var countedBefore = before == null ? null : toDomain(before);
</#if>
<#if (aggregate.computedFields![])?has_content>
        var whole = toDomain(entity);
        whole.compute();
<#list aggregate.computedFields as c>
        entity.set${c.name?cap_first}(whole.get${c.name?cap_first}());
</#list>
</#if>
        var saved = repository.saveAndFlush(entity);
<#list (aggregate.counters![]) as counter>
        ${counter.beanName}.apply(countedBefore, toDomain(saved));
</#list>
<#if stateTopic??>
        publishState(saved);
</#if>
        return saved;
    }

    /** Gone where it is still kept. */
    public void drop(${aggregate.name}Entity entity) {
<#list (aggregate.counters![]) as counter>
        ${counter.beanName}.apply(toDomain(entity), null);
</#list>
        repository.deleteById(entity.getId());
        repository.flush();
<#if deletedTopic??>
        publishDeleted(entity.getId());
</#if>
    }
</#if>
<#if stateTopic??>

    /** This aggregate feeds a read model: its whole state travels on every change (event-carried state transfer). */
    private void publishState(${aggregate.name}Entity state) {
        try {
            stateStream.send("${jstr(stateTopic)}", stateMapper.writeValueAsString(state));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize the state of ${jstr(aggregate.name)}", e);
        }
    }

    /**
     * Rebuild of the read models fed by this aggregate: on startup the whole current state is
     * published again, so a consumer added later (or one that lost its data) catches up. The
     * consumers upsert by id, so publishing twice is harmless. Turn it off with
     * modux.state.republish-on-startup=false.
     */
    @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
    public void republishStateOnStartup(org.springframework.boot.context.event.ApplicationReadyEvent ready) {
        if (!ready.getApplicationContext().getEnvironment()
                .getProperty("modux.state.republish-on-startup", Boolean.class, true)) return;
        repository.findAll().forEach(this::publishState);
    }

    private void publishDeleted(Object id) {
        stateStream.send("${jstr(deletedTopic)}", "{\"id\":\"" + id + "\"}");
    }
</#if>

}
