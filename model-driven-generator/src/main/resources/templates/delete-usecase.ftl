<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.usecases.${aggregate.name?lower_case}.delete;

import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.out.${aggregate.name}Repository;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.vo.${aggregate.name}Id;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// An explicit bean name: a use case the model names Delete${javaComment(aggregate.name)} is another class with
// the same simple name, and Spring's default name would clash.
@Service("${jstr(aggregate.name?uncap_first)}CrudDeleteUseCase")
@RequiredArgsConstructor
public class Delete${aggregate.name}UseCase {

    final ${aggregate.name}Repository repository;

    @Transactional
<#if aggregate.crudRoles?? && aggregate.crudRoles.delete?has_content>
    ${guard(aggregate.crudRoles.delete, project.packageName)}
</#if>
    public void handle(Delete${aggregate.name}Command command) {
<#if !(aggregate.deletable!true)>
        // deletable: false in the model
        throw ${project.packageName}.application.BusinessRuleException.forbidden(
                "<#if uiEs>No se puede eliminar<#else>It cannot be deleted</#if>");
<#else>
        repository.deleteAllById(command.ids().stream()
                .map(Long::valueOf)
                .map(${aggregate.name}Id::new)
                .toList());
</#if>
    }

}
