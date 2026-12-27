<#include "input-requirements.ftl">
package ${project.packageName}.${module.slug}.application.usecases.${usecase.name?lower_case?replace("[^a-z0-9]","",'r')};

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
<#assign importedDeps = []>
<#if usecase.steps?has_content>
<#list usecase.steps as step>
<#if (step.type == "ReadAggregate" || step.type == "CallAggregateOperation" || step.type == "SaveAggregate") && step.aggregate??>
<#if !importedDeps?seq_contains(step.aggregate.name + "Repo")>
<#assign importedDeps = importedDeps + [step.aggregate.name + "Repo"]>
import ${project.packageName}.${module.slug}.application.out.${step.aggregate.name}Repository;
</#if>
</#if>
<#if step.type == "CallGateway" && step.gateway??>
<#if !importedDeps?seq_contains(step.gateway.name + "Gw")>
<#assign importedDeps = importedDeps + [step.gateway.name + "Gw"]>
import ${project.packageName}.${module.slug}.application.out.${step.gateway.className}Gateway;
</#if>
</#if>
<#if step.type == "CallUseCase" && step.useCase??>
<#if !importedDeps?seq_contains(step.useCase.name + "UC")>
<#assign importedDeps = importedDeps + [step.useCase.name + "UC"]>
import ${project.packageName}.${module.slug}.application.usecases.${step.useCase.name?lower_case?replace("[^a-z0-9]","",'r')}.${step.useCase.className}UseCase;
</#if>
</#if>
</#list>
</#if>
<#if usecase.needsStreamBridge>
import org.springframework.cloud.stream.function.StreamOperations;
</#if>
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

@ExtendWith(MockitoExtension.class)
class ${usecase.className}UseCaseTest {

<#if usecase.guardedVersion??>
    @Mock
    ${project.packageName}.${module.slug}.application.out.BatonCommands batonCommands;
</#if>
<#assign declaredMocks = []>
<#if usecase.steps?has_content>
<#list usecase.steps as step>
<#if (step.type == "ReadAggregate" || step.type == "CallAggregateOperation" || step.type == "SaveAggregate") && step.aggregate??>
<#if !declaredMocks?seq_contains(step.aggregate.name + "Repository")>
<#assign declaredMocks = declaredMocks + [step.aggregate.name + "Repository"]>
    @Mock
    ${step.aggregate.name}Repository ${step.aggregate.name?uncap_first}Repository;

</#if>
</#if>
<#if step.type == "CallGateway" && step.gateway??>
<#if !declaredMocks?seq_contains(step.gateway.name + "Gateway")>
<#assign declaredMocks = declaredMocks + [step.gateway.name + "Gateway"]>
    @Mock
    ${step.gateway.className}Gateway ${step.gateway.name?lower_case}Gateway;

</#if>
</#if>
<#if step.type == "CallUseCase" && step.useCase??>
<#if !declaredMocks?seq_contains(step.useCase.name + "UseCase")>
<#assign declaredMocks = declaredMocks + [step.useCase.name + "UseCase"]>
    @Mock
    ${step.useCase.className}UseCase ${step.useCase.className?uncap_first}UseCase;

</#if>
</#if>
</#list>
</#if>
<#list usecase.steps![] as step>
<#if step.type == "ApplyModelMapping" && step.mapper?? && !declaredMocks?seq_contains(step.mapper.mapperClass + "Mapper")>
<#assign declaredMocks = declaredMocks + [step.mapper.mapperClass + "Mapper"]>
    // the real mapper (its rules are the model's): a bare mock would map to null
    @org.mockito.Spy
    ${project.packageName}.${module.slug}.application.mappers.${step.mapper.mapperClass}Mapper ${step.mapper.mapperClass?uncap_first}Mapper =
            new ${project.packageName}.${module.slug}.application.mappers.${step.mapper.mapperClass}Mapper(<#if step.mapper.hasCustomPart!false>(source, mapped) -> mapped</#if>);

</#if>
<#if step.type == "SaveAggregate" && step.aggregate?? && (step.aggregate.invariants![])?has_content && (step.aggregateLoaded!false) && !declaredMocks?seq_contains(step.aggregate.name + "Invariants")>
<#assign declaredMocks = declaredMocks + [step.aggregate.name + "Invariants"]>
    @Mock
    ${project.packageName}.${module.slug}.domain.aggregates.${step.aggregate.name?lower_case}.${step.aggregate.name}Invariants ${step.aggregate.name?uncap_first}Invariants;

</#if>
<#if step.operationCall?? && !declaredMocks?seq_contains(step.operationClass)>
<#assign declaredMocks = declaredMocks + [step.operationClass]>
    @Mock
    ${project.packageName}.${module.slug}.domain.aggregates.${step.aggregate.name?lower_case}.${step.operationClass} ${step.operationClass?uncap_first};

</#if>
</#list>
<#if usecase.usesSequences!false>
    @Mock
    ${project.packageName}.${module.slug}.application.out.Sequences sequences;

</#if>
<#if usecase.usesCurrentUser!false>
    @Mock
    ${project.packageName}.${module.slug}.application.out.CurrentUser currentUser;

</#if>
<#if usecase.steps?has_content && usecase.steps?filter(s -> s.type == "Custom")?has_content>
    @Mock
    ${usecase.className}Steps steps;

</#if>
<#if usecase.needsStreamBridge>
    @Mock
    StreamOperations streamBridge;

</#if>
<#list (usecase.steps![])?filter(s -> s.integrationClass??) as step>
    @Mock
    ${project.packageName}.${module.slug}.application.out.integration.${step.integrationClass}Publisher ${step.integrationClass?uncap_first}Publisher;

</#list>
<#list (usecase.steps![])?filter(s -> s.type == "CallRemoteUseCase") as step>
    @Mock
    ${project.packageName}.${module.slug}.application.out.remote.${step.remote.className}Client ${step.remote.var}Client;

</#list>
    @InjectMocks
    ${usecase.className}UseCase useCase;

<#assign reads = (usecase.steps![])?filter(s -> s.type == "ReadAggregate" && (s.idField?? || s.keyField??))>
<#if reads?has_content>
<#assign firstRead = reads[0]>
    @Test
    void rejects_an_unknown_${firstRead.aggregate.name?lower_case}() {
        // the repository mock knows no ${javaComment(firstRead.aggregate.name)}: the use case must say so, not fail
        var command = new ${usecase.className}Command(<#if inputModel?? && inputModel.fields?has_content><#list inputModel.fields as field><#if field.name == (firstRead.idField!firstRead.keyField)><#if field.basicType?? && field.basicType && field.type == "integer">1<#elseif field.basicType?? && field.basicType && (field.type == "string" || field.type == "")>"1"<#elseif !(field.basicType?? && field.basicType)>"1"<#else>1L</#if><#else>null</#if><#sep>, </#sep></#list><#else>1L</#if>);
        org.junit.jupiter.api.Assertions.assertThrows(
                ${project.packageName}.application.BusinessRuleException.class, () -> useCase.handle(command));
    }
<#else>
    @Test
    void should_execute_successfully() {
<#-- a mandatory text has one ("1", which is an id too); the rest may be left out -->
<#function given f><#return (((f.basicType!false) && (f.type!"") == "string" && !(f.enumId?has_content) && (f.validations![])?filter(v -> ["NotNull", "NotEmpty", "NotBlank"]?seq_contains(v.type))?has_content))?then('"1"', "null")></#function>
        var command = new ${usecase.className}Command(<#if inputModel?? && inputModel.fields?has_content><#list inputModel.fields as field>${given(field)}<#sep>, </#sep></#list><#else>null</#if>);
<#assign customs = (usecase.steps![])?filter(s -> s.type == "Custom")>
<#assign resultStub><#if outputModel??>new ${usecase.className}Result(<#list (outputModel.fields![]) as f>null<#sep>, </#sep></#list>)</#if></#assign>
<#if (outputModel?? || usecase.outcome??) && customs?has_content>
        // the last custom step decides the result the later steps read
        org.mockito.Mockito.when(steps.${customs?last.name?uncap_first?replace("[^a-zA-Z0-9]","",'r')}(org.mockito.ArgumentMatchers.any()<#list (customs?last.remoteParams![])?filter(r -> r.hasResponse) as r>, org.mockito.ArgumentMatchers.any()</#list>))
<#if usecase.outcome??>
                .thenReturn(new ${usecase.outcome.className}(<#if outputModel??>${resultStub}<#if usecase.outcome.fields?has_content>, </#if></#if><#list usecase.outcome.fields as f>null<#sep>, </#sep></#list>));
<#else>
                .thenReturn(${resultStub});
</#if>
</#if>
        assertDoesNotThrow(() -> useCase.handle(command));
    }
</#if>
<#-- Check the actual Mateu action and Jakarta metadata for the default scalar form. -->
<#assign inputs = (inputModel.fields)![]>
<#assign outputs = (outputModel.fields)![]>
<#assign required = inputs?filter(f -> (f.basicType!false) && inputRequirement(f, textInput(f))?has_content)>
<#if (usecase.exposedAsUi!false) && ["", "FORM"]?seq_contains((usecase.pageTemplate!"")?trim?upper_case)
        && required?has_content && !(inputs + outputs)?filter(f -> !(f.basicType!false) || f.modelId?has_content)?has_content>
<#assign page = project.packageName + "." + module.slug + ".infra.in.ui.pages." + usecase.name?lower_case?replace("[^a-z0-9]","",'r') + "." + usecase.className + "Page">
<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>

    @Test
    void the_form_reports_missing_inputs_before_calling_the_use_case() {
        var operation = org.mockito.Mockito.mock(${usecase.className}UseCase.class);
        var page = new ${page}(operation);
        var error = org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                page::${usecase.className?uncap_first});
        org.junit.jupiter.api.Assertions.assertEquals("<#if uiEs>Faltan datos obligatorios<#else>Missing required fields</#if>: <#list required as field>${jstr((field.label?? && field.label?has_content)?then(field.label, field.name))}<#sep>, </#sep></#list>", error.getMessage());
        org.mockito.Mockito.verifyNoInteractions(operation);
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
<#list required as field>
            org.junit.jupiter.api.Assertions.assertFalse(validator.validateProperty(page, "${jstr(field.name)}").isEmpty(), "${jstr(field.name)}");
<#if inputRequirement(field, textInput(field)) == "NotBlank">
            org.junit.jupiter.api.Assertions.assertTrue(validator.validateValue(${page}.class, "${jstr(field.name)}", " ").stream()
                    .anyMatch(v -> v.getConstraintDescriptor().getAnnotation() instanceof jakarta.validation.constraints.NotBlank),
                    "${jstr(field.name)}");
</#if>
</#list>
        }
    }
</#if>
<#-- the model's own validations: a command that lacks a required field does not pass -->
<#list (inputModel.fields)![] as field>
<#if (field.validations![])?filter(v -> ["NotNull", "NotEmpty", "NotBlank"]?seq_contains(v.type))?has_content>
<#assign component = field.name + ((field.basicType!false) || field.type!"" == "array" || field.enumId?has_content || (field.holds!false))?then("", "Id")>

    @Test
    void rejects_a_command_without_${field.name}() {
        var command = new ${usecase.className}Command(<#list inputModel.fields as f>null<#sep>, </#sep></#list>);
        try (var validation = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            org.junit.jupiter.api.Assertions.assertTrue(validation.getValidator().validate(command).stream()
                    .anyMatch(v -> v.getPropertyPath().toString().equals("${component}")));
        }
    }
</#if>
</#list>
}
