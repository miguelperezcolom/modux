<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.usecases.${aggregate.name?lower_case}.create;
<#assign safeFields = aggregate.fields?filter(f -> f.name != "id")>

import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.out.${aggregate.name}Repository;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.${aggregate.name};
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

// An explicit bean name: a use case the model names Create${javaComment(aggregate.name)} is another class with
// the same simple name, and Spring's default name would clash.
@Service("${jstr(aggregate.name?uncap_first)}CrudCreateUseCase")
@RequiredArgsConstructor
public class Create${aggregate.name}UseCase {

    final ${aggregate.name}Repository repository;
<#if aggregate.invariants?has_content>
    final ${aggregate.name}Invariants invariants;
</#if>

    @Transactional
<#if aggregate.crudRoles?? && aggregate.crudRoles.create?has_content>
    ${guard(aggregate.crudRoles.create, project.packageName)}
</#if>
    public String handle(Create${aggregate.name}Command command) {
<#if !(aggregate.creatable!true)>
        // creatable: false in the model
        throw ${project.packageName}.application.BusinessRuleException.forbidden(
                "<#if uiEs>Solo se crea mediante sus casos de uso<#else>It is created only by its use cases</#if>");
<#else>
        var aggregate = ${aggregate.name}.of(
<#list safeFields as field>
    <#if field.type == "ValueObject">
        <#if field.isEnum>
                ${project.packageName}.application.BusinessRuleException.oneOf(${field.name?cap_first}.class, "${field.name}", command.${field.name}())<#sep>,</#sep>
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
        invariants.check(new ${aggregate.name}Context(aggregate));
</#if>
<#list (aggregate.uniqueKeyFinders![]) as key>
        // unique key (<#list key.fields as f>${javaComment(f.name)}<#sep>, </#sep></#list>): no other ${javaComment(aggregate.name)} may hold it
        if (<#list key.fields as f>aggregate.get${f.name?cap_first}() != null<#sep> && </#sep></#list>) {
            repository.${key.method}(<#list key.fields as f>aggregate.get${f.name?cap_first}()<#sep>, </#sep></#list>)
                    .filter(other -> !other.getId().equals(aggregate.getId()))
                    .ifPresent(other -> {
                        throw ${project.packageName}.application.BusinessRuleException.conflict(
                                "${jstr(aggregate.name)} <#if uiEs>ya existe con<#else>already exists with</#if> <#list key.fields as f>${jstr(f.name)} " + aggregate.get${f.name?cap_first}() + "<#sep>, </#sep></#list>");
                    });
        }
</#list>
        return repository.save(aggregate).value().toString();
</#if>
    }

}
