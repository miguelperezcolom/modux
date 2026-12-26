package ${project.packageName}.${module.slug}.application.usecases.${usecase.name?lower_case?replace("[^a-z0-9]","",'r')};

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

// modux-scenario:${javaComment(key)}
class ${exampleClass} {
    @Test
    @DisplayName("${jstr(title)}")
    void answers_as_specified() {
        var command = new ${usecase.className}Command(${example.arguments?join(", ")});
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory()) {
            var violations = factory.getValidator().validate(command);
            assertTrue(violations.isEmpty(), violations::toString);
        }
<#if example.event??>
        var stream = org.mockito.Mockito.mock(org.springframework.cloud.stream.function.StreamOperations.class);
        var useCase = new ${usecase.className}UseCase(stream);
        useCase.handle(command);
        var sent = org.mockito.ArgumentCaptor.forClass(${project.packageName}.${module.slug}.domain.events.${example.event}Event.class);
        org.mockito.Mockito.verify(stream).send(org.mockito.ArgumentMatchers.eq("${jstr(example.topic)}"), sent.capture());
        org.mockito.Mockito.verifyNoMoreInteractions(stream);
        var result = sent.getValue();
<#else>
        var useCase = new ${usecase.className}UseCase(<#list example.mappers as mapper>new ${project.packageName}.${module.slug}.application.mappers.${mapper}Mapper()<#sep>, </#sep></#list>);
        var result = useCase.handle(command);
</#if>
        assertNotNull(result);
<#list example.assertions as check>
<#if check.type == "number" || check.type == "money">
        assertNotNull(result.${check.field}());
        assertEquals(0, ${check.expected}.compareTo(result.${check.field}()), "${check.field}");
<#else>
        assertEquals(${check.expected}, result.${check.field}(), "${check.field}");
</#if>
</#list>
    }
}
