<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.infra.out.persistence;
<#assign safeFields = aggregate.fields?filter(f -> f.name != "id")>
<#-- tenancy / access policies, checked on the current-state snapshot -->
<#assign guarded = aggregate.guarded!false>

import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.out.${aggregate.name}Repository;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.${aggregate.name};
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.vo.${aggregate.name}Id;
<#list safeFields as field>
    <#if field.type == "ValueObject">
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.vo.${field.name?cap_first};
    </#if>
</#list>
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Event-sourced implementation of {@link ${javaComment(aggregate.name)}Repository}. Every change is appended to the
 * ${javaComment(aggregate.name)} event store (the source of truth); a current-state snapshot is kept for reads and
 * the CRUD UI. {@code findById} folds the event stream via {@link ${javaComment(aggregate.name)}EventSourcing},
 * falling back to the snapshot until that fold is implemented.
 */
@Service
@RequiredArgsConstructor
public class ${aggregate.name}EventSourcedRepository implements ${aggregate.name}Repository {

    final ${aggregate.name}EntityRepository repository;
    final ${aggregate.name}EventAppender eventAppender;
    final ${aggregate.name}EventCodec eventCodec;
    final ${aggregate.name}EventSourcing eventSourcing;
<#if guarded>
    /** Which aggregates the caller may reach (its scope, the access policies), judged on their snapshot. */
    final ${aggregate.name}Access access;
</#if>
<#if stateTopic??>
    final org.springframework.cloud.stream.function.StreamOperations stateStream;
    final com.fasterxml.jackson.databind.ObjectMapper stateMapper;
</#if>

    @Override
    public Optional<${aggregate.name}> findById(${aggregate.name}Id id) {
<#if guarded>
        // out of reach: not found, whatever its history says
        var current = repository.findById(id.value());
        if (current.isPresent() && !access.visible(current.get())) return Optional.empty();
</#if>
        var events = eventAppender.history(String.valueOf(id.value()));
        if (!events.isEmpty()) {
            var decoded = events.stream()
                    .map(e -> eventCodec.decode(e.getEventType(), e.getPayload()))
                    .toList();
            var rebuilt = eventSourcing.replay(id, decoded);
            if (rebuilt != null) {
                return Optional.of(rebuilt);
            }
        }
        // fall back to the current-state snapshot until the fold hook is implemented
        return repository.findById(id.value())<#if guarded>.filter(access::visible)</#if>.map(this::toDomain);
    }

    @Override
    public List<${aggregate.name}> findAll() {
        return repository.findAll().stream()<#if guarded>.filter(access::visible)</#if>.map(this::toDomain).toList();
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    public ${aggregate.name}Id save(${aggregate.name} domain) {
<#if guarded>
        var entity = toEntity(domain);
        // stamped with the caller's scope when new; an existing one keeps its own and must be within reach
        access.prepare(entity, entity.getId() == null ? null : repository.findById(entity.getId()).orElse(null));
        var snapshot = repository.save(entity);
<#else>
        var snapshot = repository.save(toEntity(domain));
</#if>
        var id = new ${aggregate.name}Id(snapshot.getId());
        var events = eventSourcing.eventsOf(domain);
        if (events.isEmpty()) {
            // no domain events of its own: the history is the sequence of states it was saved in
            eventAppender.append(String.valueOf(snapshot.getId()), "${jstr(aggregate.name)}<#if uiEs>Guardado<#else>Saved</#if>", snapshot);
        }
        for (var event : events) {
            eventAppender.append(String.valueOf(snapshot.getId()), event);
        }
<#if stateTopic??>
        publishState(snapshot);
</#if>
        return id;
    }

    @Override
    public void deleteAllById(List<${aggregate.name}Id> selectedIds) {
<#if guarded>
        repository.findAllById(selectedIds.stream().map(${aggregate.name}Id::value).toList()).forEach(access::checkVisible);
</#if>
        repository.deleteAllById(selectedIds.stream().map(${aggregate.name}Id::value).toList());
<#if deletedTopic??>
        selectedIds.forEach(selected -> publishDeleted(selected.value()));
</#if>
    }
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

    private ${aggregate.name} toDomain(${aggregate.name}Entity entity) {
        return new ${aggregate.name}(
                new ${aggregate.name}Id(entity.getId()),
<#list safeFields as field>
    <#if field.type == "ValueObject">
        <#if field.isEnum>
                entity.get${field.name?cap_first}() != null ? ${field.name?cap_first}.valueOf(entity.get${field.name?cap_first}()) : null<#sep>,</#sep>
        <#else>
                new ${field.name?cap_first}(entity.get${field.name?cap_first}())<#sep>,</#sep>
        </#if>
    <#elseif field.type == "Entity">
                entity.get${field.name?cap_first}Id()<#sep>,</#sep>
    <#else>
                entity.get${field.name?cap_first}()<#sep>,</#sep>
    </#if>
</#list>
        );
    }

    private ${aggregate.name}Entity toEntity(${aggregate.name} domain) {
        return new ${aggregate.name}Entity(
                domain.getId() != null ? domain.getId().value() : null,
<#list safeFields as field>
    <#if field.type == "ValueObject">
        <#if field.isEnum>
                domain.get${field.name?cap_first}() != null ? domain.get${field.name?cap_first}().name() : null<#sep>,</#sep>
        <#else>
                domain.get${field.name?cap_first}() != null ? domain.get${field.name?cap_first}().value() : null<#sep>,</#sep>
        </#if>
    <#elseif field.type == "Entity">
                domain.get${field.name?cap_first}Id()<#sep>,</#sep>
    <#else>
                domain.get${field.name?cap_first}()<#sep>,</#sep>
    </#if>
</#list>
<#if aggregate.scope?? && !aggregate.scope.declared>
                <#if safeFields?has_content>, </#if>null
</#if>
        );
    }
}
