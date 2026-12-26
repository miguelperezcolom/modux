package ${project.packageName}.${module.slug}.application.sagas;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ${saga.name}: its steps, one after another and in one transaction, with what the event that started it
 * says. They are written by hand (see {@link ${saga.name?cap_first}Steps}); a saga made only of use
 * cases is a workflow, and the engine runs it.
 */
@Service
@RequiredArgsConstructor
public class ${saga.name?cap_first}Saga {

<#if saga.steps?has_content>
    final ${saga.name?cap_first}Steps steps;

</#if>
    @Transactional
    public void execute(String payload) {
<#list saga.steps![] as step>
        steps.${step.name?uncap_first?replace("[^a-zA-Z0-9]","",'r')}(payload);
</#list>
    }
}
