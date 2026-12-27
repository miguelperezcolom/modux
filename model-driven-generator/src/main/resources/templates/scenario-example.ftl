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
        var useCase = new ${usecase.className}UseCase(<#list example.mappers as mapper>new ${project.packageName}.${module.slug}.application.mappers.${mapper}Mapper()<#sep>, </#sep></#list>);
        var result = useCase.handle(command);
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
