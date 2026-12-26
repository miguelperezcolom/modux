<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.usecases.${aggregate.name?lower_case}.update;
<#assign safeFields = aggregate.fields?filter(f -> f.name != "id")>

import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.out.${aggregate.name}Repository;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.vo.${aggregate.name}Id;
<#list safeFields as field>
    <#if field.type == "ValueObject">
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.vo.${field.name?cap_first};
    </#if>
</#list>
<#if aggregate.invariants?has_content>
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.${aggregate.name}Invariants;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.${aggregate.name}Context;
</#if>
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// An explicit bean name: a use case the model names Update${javaComment(aggregate.name)} is another class with
// the same simple name, and Spring's default name would clash.
@Service("${jstr(aggregate.name?uncap_first)}CrudUpdateUseCase")
@RequiredArgsConstructor
public class Update${aggregate.name}UseCase {

<#if !(aggregate.behavioural!false)>
    final ${aggregate.name}Repository repository;
</#if>
<#if aggregate.invariants?has_content && !(aggregate.behavioural!false)>
    final ${aggregate.name}Invariants invariants;
</#if>

    @Transactional
<#if aggregate.crudRoles?? && aggregate.crudRoles.update?has_content>
    @org.springframework.security.access.prepost.PreAuthorize("hasAnyRole(${jstr(aggregate.crudRoles.update?map(r -> "'" + r + "'")?join(", "))})")
    @org.springframework.security.authorization.method.HandleAuthorizationDenied(handlerClass = ${project.packageName}.application.Forbidden.class)
</#if>
    public void handle(Update${aggregate.name}Command command) {
<#if aggregate.behavioural!false>
        // ${javaComment(aggregate.name)} changes through its operations, each one with its rules: a generic
        // update would overwrite the whole state and skip them.
        throw ${project.packageName}.application.BusinessRuleException.conflict(
                "${jstr(aggregate.name)} <#if uiEs>no se edita directamente: usa<#else>is not edited directly: use</#if> <#list aggregate.operations as op>«${jstr(op.name)}»<#sep>, </#sep></#list>");
<#else>
        var entity = repository.findById(new ${aggregate.name}Id(Long.valueOf(command.id()))).orElseThrow();
<#if aggregate.versioned!false>
        // optimistic locking: the edit was made on the version it sends back, or someone saved since
        if (command.version() != null && !command.version().equals(entity.getVersion())) {
            throw ${project.packageName}.application.BusinessRuleException.conflict(
                    "<#if uiEs>Otra persona ha modificado ${jstr(aggregate.name)} mientras lo editabas: vuelve a cargarlo<#else>${jstr(aggregate.name)} was changed by someone else while you were editing it: reload it</#if>");
        }
</#if>
        entity.update(
<#list safeFields as field>
    <#if field.readonly!false>
                entity.get${field.name?cap_first}<#if field.type == "Entity">Id</#if>()<#sep>,</#sep>
    <#elseif field.type == "ValueObject">
        <#if field.isEnum>
                (command.${field.name}() == null || command.${field.name}().isBlank() ? null : ${field.name?cap_first}.valueOf(command.${field.name}()))<#sep>,</#sep>
        <#else>
                new ${field.name?cap_first}(command.${field.name}())<#sep>,</#sep>
        </#if>
    <#elseif field.type == "Entity">
                command.${field.name}Id()<#sep>,</#sep>
    <#else>
                command.${field.name}()<#sep>,</#sep>
    </#if>
</#list>
        );
<#if aggregate.invariants?has_content>
        invariants.check(new ${aggregate.name}Context(entity));
</#if>
<#list (aggregate.uniqueKeyFinders![]) as key>
        // unique key (<#list key.fields as f>${javaComment(f.name)}<#sep>, </#sep></#list>): no other ${javaComment(aggregate.name)} may hold it
        if (<#list key.fields as f>entity.get${f.name?cap_first}() != null<#sep> && </#sep></#list>) {
            repository.${key.method}(<#list key.fields as f>entity.get${f.name?cap_first}()<#sep>, </#sep></#list>)
                    .filter(other -> !other.getId().equals(entity.getId()))
                    .ifPresent(other -> {
                        throw ${project.packageName}.application.BusinessRuleException.conflict(
                                "${jstr(aggregate.name)} <#if uiEs>ya existe con<#else>already exists with</#if> <#list key.fields as f>${jstr(f.name)} " + entity.get${f.name?cap_first}() + "<#sep>, </#sep></#list>");
                    });
        }
</#list>
        repository.save(entity);
</#if>
    }

}
