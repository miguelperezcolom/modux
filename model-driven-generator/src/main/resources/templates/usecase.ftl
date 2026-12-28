<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
package ${project.packageName}.${module.slug}.application.usecases.${usecase.name?lower_case?replace("[^a-z0-9]","",'r')};
<#-- With an outbox the event is stored with the state change, so a use case that may publish is one
     transaction: a PublishDomainEvent step, a save (the repository publishes the aggregate's state) or
     custom steps (they inject publishers themselves); a correlative number (SEQUENCE) is taken inside
     the transaction that saves it; and two saves are both done or neither -->
<#assign usecaseTransactional = usecase.guardedVersion?? || (usecase.transactionBoundary?? && usecase.transactionBoundary?has_content)
    || ((service.outboxEnabled!false) && (usecase.steps![])?filter(s -> s.type == "PublishDomainEvent" || s.type == "SaveAggregate" || s.type == "Custom")?has_content)
    || (usecase.usesSequences!false)
    || (usecase.steps![])?filter(s -> s.type == "SaveAggregate")?size gt 1>
<#-- Aggregate-level imports for ReadAggregate / SaveAggregate / CallAggregateOperation steps -->
<#assign aggregateImports = []>
<#if usecase.steps?has_content>
<#list usecase.steps as step>
<#if (step.type == "ReadAggregate" || step.type == "CallAggregateOperation" || step.type == "SaveAggregate") && step.aggregate??>
    <#if !aggregateImports?seq_contains(step.aggregate.name)>
        <#assign aggregateImports = aggregateImports + [step.aggregate.name]>
    </#if>
</#if>
</#list>
</#if>
<#list aggregateImports as aggName>
import ${project.packageName}.${module.slug}.application.out.${aggName}Repository;
import ${project.packageName}.${module.slug}.domain.aggregates.${aggName?lower_case}.${aggName};
import ${project.packageName}.${module.slug}.domain.aggregates.${aggName?lower_case}.vo.${aggName}Id;
</#list>
<#-- Gateway imports -->
<#if usecase.steps?has_content>
<#list usecase.steps as step>
<#if step.type == "CallGateway" && step.gateway??>
import ${project.packageName}.${module.slug}.application.out.${step.gateway.className}Gateway;
</#if>
</#list>
</#if>
<#-- Called use-case imports -->
<#if usecase.steps?has_content>
<#list usecase.steps as step>
<#if step.type == "CallUseCase" && step.useCase??>
import ${project.packageName}.${module.slug}.application.usecases.${step.useCase.name?lower_case?replace("[^a-z0-9]","",'r')}.${step.useCase.className}UseCase;
import ${project.packageName}.${module.slug}.application.usecases.${step.useCase.name?lower_case?replace("[^a-z0-9]","",'r')}.${step.useCase.className}Command;
</#if>
</#list>
</#if>
<#-- Domain event imports for PublishDomainEvent steps -->
<#if usecase.steps?has_content>
<#list usecase.steps as step>
<#if step.type == "PublishDomainEvent" && step.domainEvent??>
import ${project.packageName}.${module.slug}.domain.events.${step.domainEvent.className}Event;
</#if>
</#list>
</#if>
<#if usecase.needsStreamBridge>
import org.springframework.cloud.stream.function.StreamOperations;
</#if>
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
<#if usecaseTransactional>
import org.springframework.transaction.annotation.Transactional;
</#if>
<#if usecase.cacheable?? && usecase.cacheable>
import org.springframework.cache.annotation.Cacheable;
</#if>
<#if usecase.allowedRoles?has_content && !localPermissions>
import org.springframework.security.access.prepost.PreAuthorize;
</#if>

<#-- its command carries the model's validations (usecase-command.ftl): checked on every call, whichever
     entry it comes through (REST, MCP, gRPC, SOAP, async, another use case) -->
<#assign validatedInput = false>
<#list (inputModel.fields)![] as f><#if (f.validations![])?has_content || (f.constraints![])?has_content><#assign validatedInput = true></#if></#list>
@Service
@RequiredArgsConstructor
<#if validatedInput>
@org.springframework.validation.annotation.Validated
</#if>
public class ${usecase.className}UseCase {

<#if usecase.guardedVersion??>
    final ${project.packageName}.${module.slug}.application.out.BatonCommands batonCommands;
</#if>
<#-- Repository fields -->
<#assign addedFields = []>
<#if usecase.steps?has_content>
<#list usecase.steps as step>
<#if (step.type == "ReadAggregate" || step.type == "CallAggregateOperation" || step.type == "SaveAggregate") && step.aggregate??>
    <#if !addedFields?seq_contains(step.aggregate.name + "Repository")>
        <#assign addedFields = addedFields + [step.aggregate.name + "Repository"]>
    final ${step.aggregate.name}Repository ${step.aggregate.name?uncap_first}Repository;
    </#if>
</#if>
<#if step.type == "SaveAggregate" && step.aggregate?? && (step.aggregate.invariants![])?has_content && (step.aggregateLoaded!false)>
    <#if !addedFields?seq_contains(step.aggregate.name + "Invariants")>
        <#assign addedFields = addedFields + [step.aggregate.name + "Invariants"]>
    /** Its invariants hold after whatever the operations did, before it is saved. */
    final ${project.packageName}.${module.slug}.domain.aggregates.${step.aggregate.name?lower_case}.${step.aggregate.name}Invariants ${step.aggregate.name?uncap_first}Invariants;
    </#if>
</#if>
<#if step.type == "CallGateway" && step.gateway??>
    <#if !addedFields?seq_contains(step.gateway.className + "Gateway")>
        <#assign addedFields = addedFields + [step.gateway.className + "Gateway"]>
    final ${step.gateway.className}Gateway ${step.gateway.className?uncap_first}Gateway;
    </#if>
</#if>
<#if step.type == "ApplyModelMapping" && step.mapper??>
    <#if !addedFields?seq_contains(step.mapper.mapperClass + "Mapper")>
        <#assign addedFields = addedFields + [step.mapper.mapperClass + "Mapper"]>
    final ${project.packageName}.${module.slug}.application.mappers.${step.mapper.mapperClass}Mapper ${step.mapper.mapperClass?uncap_first}Mapper;
    </#if>
</#if>
<#if step.type == "CallUseCase" && step.useCase??>
    <#if !addedFields?seq_contains(step.useCase.className + "UseCase")>
        <#assign addedFields = addedFields + [step.useCase.className + "UseCase"]>
    final ${step.useCase.className}UseCase ${step.useCase.className?uncap_first}UseCase;
    </#if>
</#if>
</#list>
</#if>
<#if usecase.needsStreamBridge>
    final StreamOperations streamBridge;
</#if>
<#if usecase.usesSequences!false>
    /** Correlative numbers (the operations' SEQUENCE fields). */
    final ${project.packageName}.${module.slug}.application.out.Sequences sequences;
</#if>
<#if usecase.usesCurrentUser!false>
    /** Who runs it: what the operations' «by whom» fields are filled with. */
    final ${project.packageName}.${module.slug}.application.out.CurrentUser currentUser;
</#if>
<#list (usecase.steps![])?filter(s -> s.type == "CallRemoteUseCase") as step>
    final ${project.packageName}.${module.slug}.application.out.remote.${step.remote.className}Client ${step.remote.var}Client;
</#list>
<#list (usecase.steps![])?filter(s -> s.integrationClass??) as step>
    final ${project.packageName}.${module.slug}.application.out.integration.${step.integrationClass}Publisher ${step.integrationClass?uncap_first}Publisher;
</#list>
<#list (usecase.steps![])?filter(s -> s.operationCall??) as step>
<#if !addedFields?seq_contains(step.operationClass)>
    <#assign addedFields = addedFields + [step.operationClass]>
    final ${project.packageName}.${module.slug}.domain.aggregates.${step.aggregate.name?lower_case}.${step.operationClass} ${step.operationClass?uncap_first};
</#if>
</#list>
<#list (usecase.steps![])?filter(s -> s.serviceCall??) as step>
<#if !addedFields?seq_contains(step.serviceClass)>
    <#assign addedFields = addedFields + [step.serviceClass]>
    final ${project.packageName}.${module.slug}.domain.services.${step.serviceClass} ${step.serviceClass?uncap_first};
</#if>
</#list>
<#if usecase.steps?has_content && usecase.steps?filter(s -> s.type == "Custom")?has_content>
    final ${usecase.className}Steps steps;
</#if>

<#if usecase.allowedRoles?has_content>
<#if localPermissions>
    ${guard(usecase.allowedRoles, project.packageName)}
<#else>
    @PreAuthorize("hasAnyRole(${jstr(usecase.allowedRoles?map(r -> "'" + r + "'")?join(", "))})")
    @org.springframework.security.authorization.method.HandleAuthorizationDenied(handlerClass = ${project.packageName}.application.Forbidden.class)
</#if>
</#if>
<#if usecase.cacheable?? && usecase.cacheable>
    @Cacheable(value = "${jstr(usecase.name?lower_case)}", <#if usecase.cacheTtlSeconds??>/* ttlSeconds=${javaComment(usecase.cacheTtlSeconds)} */</#if>)
</#if>
<#if usecaseTransactional>
    @Transactional
</#if>
<#assign customSteps = (usecase.steps![])?filter(s -> s.type == "Custom")>
    public <#if outputModel??>${usecase.className}Result<#else>void</#if> handle(<#if validatedInput>@jakarta.validation.Valid </#if>${usecase.className}Command <#if usecase.systemInputs?has_content>given<#else>command</#if>) {
<#if usecase.guardedVersion??>
        batonCommands.require("${jstr(usecase.id)}", "${jstr(usecase.guardedVersion)}", <#if usecase.systemInputs?has_content>given<#else>command</#if>);
</#if>
<#if usecase.systemInputs?has_content>
        // who runs it and when: the system's to say, whatever the caller sent
        var command = new ${usecase.className}Command(<#list inputModel.fields as field><#if usecase.systemInputs[field.name]??>${usecase.systemInputs[field.name]}<#else>given.<#if field.basicType!false>${field.name}<#elseif (field.type!"") == "array" || (field.holds!false) || (field.enumId?has_content)>${field.name}<#else>${field.name}Id</#if>()</#if><#sep>, </#sep></#list>);
</#if>
<#if outputModel??>
        ${usecase.className}Result result = null;
</#if>
<#assign body>
<#if usecase.steps?has_content>
<#list usecase.steps as step>
<#if step.type == "ReadAggregate" && step.aggregate?? && step.keyField??>
        <#-- found by its natural key (the command carries the locator, not the id) -->
        var ${step.at?uncap_first} = ${step.aggregate.name?uncap_first}Repository
                .${step.keyMethod}(command.${step.keyField}())
                .orElseThrow(() -> ${project.packageName}.application.BusinessRuleException.notFound(
                        "${jstr(step.aggregate.name)} " + command.${step.keyField}() + "<#if uiEs> no existe<#else> does not exist</#if>"));
<#if step.notThe??>
        // two of a kind have to be two (each is saved whole: the second save would undo the first)
        if (java.util.Objects.equals(${step.notThe.at}.getId(), ${step.at?uncap_first}.getId())) {
            throw ${project.packageName}.application.BusinessRuleException.conflict(
                    "<#if uiEs>${jstr(step.notThe.at)} y ${jstr(step.at?uncap_first)} son el mismo ${jstr(step.aggregate.name)}<#else>${jstr(step.notThe.at)} and ${jstr(step.at?uncap_first)} are the same ${jstr(step.aggregate.name)}</#if>");
        }
</#if>
<#elseif step.type == "ReadAggregate" && step.aggregate??>
        var ${step.at?uncap_first} = ${step.aggregate.name?uncap_first}Repository
                .findById(new ${step.aggregate.name}Id(Long.valueOf(String.valueOf(${step.idExpr!("command." + (step.idField!"") + "()")}))))
                .orElseThrow(() -> ${project.packageName}.application.BusinessRuleException.notFound(
                        "${jstr(step.aggregate.name)} " + ${step.idExpr!("command." + (step.idField!"") + "()")} + "<#if uiEs> no existe<#else> does not exist</#if>"));
<#if step.notThe??>
        // two of a kind have to be two (each is saved whole: the second save would undo the first)
        if (java.util.Objects.equals(${step.notThe.at}.getId(), ${step.at?uncap_first}.getId())) {
            throw ${project.packageName}.application.BusinessRuleException.conflict(
                    "<#if uiEs>${jstr(step.notThe.at)} y ${jstr(step.at?uncap_first)} son el mismo ${jstr(step.aggregate.name)}<#else>${jstr(step.notThe.at)} and ${jstr(step.at?uncap_first)} are the same ${jstr(step.aggregate.name)}</#if>");
        }
</#if>
<#elseif step.type == "CallAggregateOperation" && step.aggregate?? && step.create??>
        <#-- a CREATE operation is the aggregate's factory; the events it registers go out after the save -->
        var ${step.create.var} = ${step.aggregate.name}.of(<#list step.create.args as a>${a?replace("{package}", project.packageName)?replace("{context}", project.packageName + "." + module.slug)}<#sep>, </#sep></#list>);
<#elseif step.type == "CallAggregateOperation" && step.aggregate??>
<#if step.plainCall??>
        <#-- a pure lifecycle transition: the aggregate guards and moves its own state -->
        ${step.at?uncap_first}.${step.operation.name?uncap_first}();
<#elseif step.operationCall??>
        ${step.at?uncap_first}.${step.operation.name?uncap_first}(${step.operationClass?uncap_first}<#if step.operationInputArgs??>, new ${project.packageName}.${module.slug}.domain.aggregates.${step.aggregate.name?lower_case}.${step.operationClass}.Input(${step.operationInputArgs})</#if>);
<#elseif step.operation??>
        ${step.at?uncap_first}.${step.operation.name?uncap_first}(/* TODO: pass operation args */);
<#else>
        // TODO: call operation on ${javaComment(step.at?uncap_first)} (operationId not resolved)
</#if>
<#elseif step.type == "SaveAggregate" && step.aggregate??>
<#if step.create??>
        var ${step.create.var} = ${step.aggregate.name}.of(<#list step.create.args as a>${a?replace("{package}", project.packageName)?replace("{context}", project.packageName + "." + module.slug)}<#sep>, </#sep></#list>);
</#if>
<#if !step.aggregateLoaded?? || !step.aggregateLoaded>
        ${step.aggregate.name} ${step.at?uncap_first} = null; // TODO: build ${javaComment(step.aggregate.name)} from command + gateway results
</#if>
<#if (step.aggregate.invariants![])?has_content && (step.aggregateLoaded!false)>
        ${step.aggregate.name?uncap_first}Invariants.check(new ${project.packageName}.${module.slug}.domain.aggregates.${step.aggregate.name?lower_case}.${step.aggregate.name}Context(${step.at?uncap_first}));
</#if>
        <#if step.savedIdVar??>var ${step.savedIdVar} = </#if>${step.aggregate.name?uncap_first}Repository.save(${step.at?uncap_first});
<#elseif step.type == "CallGateway" && step.gateway??>
<#if step.gatewayOperation??>
        <#if step.responseVar??>var ${step.responseVar} = </#if>${step.gateway.className?uncap_first}Gateway.${step.gatewayOperation.name?uncap_first}(<#if step.paramArgs??><#list step.paramArgs as a>${a.expr}<#sep>, </#sep></#list><#if step.argFields?? && step.argFields?has_content>, </#if></#if><#if step.argFields??><#list step.argFields as a><#if a.expr??>${a.expr}<#elseif a.matched>command.${a.name}()<#else>null /* TODO: ${javaComment(a.name)} */</#if><#sep>, </#sep></#list></#if>);
<#else>
        // TODO: call gateway ${javaComment(step.gateway.className?uncap_first)}Gateway (operation not resolved)
</#if>
<#elseif step.type == "PublishDomainEvent" && step.domainEvent??>
<#if step.onlyIf??>
        if (${step.onlyIf}) {
</#if>
<#if step.integrationClass??>
        ${step.integrationClass?uncap_first}Publisher.publish(new ${project.packageName}.${module.slug}.application.out.integration.${step.integrationClass}(<#if step.argFields??><#list step.argFields as a><#if a.expr??>${a.expr}<#elseif a.matched>command.${a.name}()<#else>null /* TODO: ${javaComment(a.name)} */</#if><#sep>, </#sep></#list></#if>));
<#else>
        streamBridge.send("${step.topic}", new ${step.domainEvent.className}Event(<#if step.aggregateIdExpr??>String.valueOf(${step.aggregateIdExpr})<#else>null /* TODO: aggregateId */</#if><#if step.argFields??><#list step.argFields as a>, <#if a.expr??>${a.expr}<#elseif a.matched>command.${javaComment(a.name)}()<#else>null /* TODO: ${javaComment(a.name)} */</#if></#list></#if>));
</#if>
<#if step.onlyIf??>
        }
</#if>
<#elseif step.serviceCall??>
        ${step.serviceClass?uncap_first}.${step.serviceCall};
<#elseif step.type == "CallRemoteUseCase">
        <#if step.remote.hasResponse>var ${step.remote.var} = </#if>${step.remote.var}Client.call(new ${project.packageName}.${module.slug}.application.out.remote.${step.remote.className}Client.Request(<#list step.remote.request as f>${f.expr}<#sep>, </#sep></#list>));
<#elseif step.type == "CallUseCase" && step.useCase??>
        ${step.useCase.className?uncap_first}UseCase.handle(/* TODO: build ${javaComment(step.useCase.className)}Command */);
<#elseif step.type == "ApplyModelMapping" && step.mapper??>
        var ${step.mapper.var} = ${step.mapper.mapperClass?uncap_first}Mapper.map(<#if step.mapper.sourceVar??>${step.mapper.sourceVar}<#else>new ${step.mapper.sourceTypeFqn!(project.packageName + "." + module.slug + ".application.mappers.dto." + step.mapper.sourceType)}(<#list step.mapper.args as a>${a}<#sep>, </#sep></#list>)</#if>);
<#elseif step.type == "ApplyModelMapping">
<#if step.modelMapping??>
        // TODO: apply model mapping "${javaComment(step.modelMapping.name)}"
<#else>
        // TODO: apply model mapping (not resolved)
</#if>
<#elseif step.type == "Custom">
<#if usecase.outcome?? && customSteps?has_content && step.id == customSteps?last.id>
        var outcome = steps.${step.name?uncap_first?replace("[^a-zA-Z0-9]","",'r')}(command<#list (step.remoteParams![])?filter(r -> r.hasResponse) as r>, ${r.var}</#list>);
<#if outputModel??>
        result = outcome.result();
</#if>
<#elseif outputModel?? && customSteps?has_content && step.id == customSteps?last.id>
        result = steps.${step.name?uncap_first?replace("[^a-zA-Z0-9]","",'r')}(command<#list (step.remoteParams![])?filter(r -> r.hasResponse) as r>, ${r.var}</#list>);
<#else>
        steps.${step.name?uncap_first?replace("[^a-zA-Z0-9]","",'r')}(command<#list (step.remoteParams![])?filter(r -> r.hasResponse) as r>, ${r.var}</#list>);
</#if>
<#else>
        // TODO: implement step "${javaComment(step.name)}" (${javaComment(step.type)})
</#if>
</#list>
<#else>
        // TODO: implement use case logic
</#if>
<#if outputModel?? && usecase.resultArgs?? && !customSteps?has_content>
        result = new ${usecase.className}Result(<#list usecase.resultArgs as a>${a}<#sep>, </#sep></#list>);
</#if>
<#if outputModel?? && (usecase.notFoundWhenEmpty!false)>
        // a lookup: an answer with nothing in it is «not there» (404), not an empty success
        var answer = result;
        if (answer == null || java.util.Arrays.stream(answer.getClass().getRecordComponents()).allMatch(c -> {
            try {
                var v = c.getAccessor().invoke(answer);
                return v == null || (v instanceof java.util.Collection<?> l && l.isEmpty()) || (v instanceof String t && t.isBlank());
            } catch (ReflectiveOperationException e) {
                return false;
            }
        })) {
            throw ${project.packageName}.application.BusinessRuleException.notFound("${jstr(usecase.name)}: nothing found");
        }
</#if>
<#if outputModel??>
        return result;
</#if>
</#assign>
<#list (usecase.steps![])?filter(s -> s.savedIdVar??) as step>
<#if body?matches("\\b" + step.savedIdVar + "\\b")?size == 1>
<#assign body = body?replace("var " + step.savedIdVar + " = ", "")>
</#if>
</#list>
${body}    }

}
