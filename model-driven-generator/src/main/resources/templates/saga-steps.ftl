package ${project.packageName}.${module.slug}.application.sagas;

/** Custom steps of the ${javaComment(saga.name)} saga — a hook implemented in the developer-owned custom module. */
public interface ${saga.name?cap_first}Steps {
<#list saga.steps as step>
<#assign method = step.name?uncap_first?replace("[^a-zA-Z0-9]","",'r')>

<#if step.type == "Custom">
    void ${method}();

    /** With what the event that started the saga says (its JSON). */
    default void ${method}(String payload) {
        ${method}();
    }
<#else>
    /** ${step.type}<#if step.gateway??> — ${step.gateway.className}Gateway.${(step.gatewayOperation.name)!'?'}</#if><#if step.aggregate??> — ${step.aggregate.name} ${(step.operation.name)!''}</#if><#if step.useCase??> — ${step.useCase.className}</#if><#if step.domainEvent??> — ${step.domainEvent.name}</#if>. */
    default void ${method}(String payload) {
        throw new UnsupportedOperationException("«${step.name?j_string}» (${saga.name}) is not written yet");
    }
</#if>
</#list>
}
