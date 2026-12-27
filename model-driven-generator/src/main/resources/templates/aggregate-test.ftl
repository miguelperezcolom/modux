package ${project.packageName}.${module.slug}.domain.aggregates.${aggregate.name?lower_case};

<#assign eventSourced = (aggregate.eventSourcingEnabled!false) || (aggregate.persistenceType!"") == "EVENT_SOURCED">
<#if eventSourced>
<#assign persistence = project.packageName + "." + module.slug + ".infra.out.persistence.">
import ${project.packageName}.${module.slug}.domain.aggregates.${aggregate.name?lower_case}.vo.${aggregate.name}Id;
<#list ["EntityRepository", "EventAppender", "EventCodec", "EventEntity", "EventProtection", "EventSourcedRepository", "EventSourcing", "EventStore"] as suffix>
import ${persistence}${aggregate.name}${suffix};
</#list>
<#if aggregate.guarded!false>
import ${persistence}${aggregate.name}Access;
</#if>
import static org.mockito.Mockito.*;
</#if>
import org.junit.jupiter.api.Test;
<#if samples??><#list aggregate.fields as f><#if (f.isEnum!false) && f.type == "ValueObject">import ${project.packageName}.${module.slug}.domain.aggregates.${aggregate.name?lower_case}.vo.${f.name?cap_first};
</#if></#list></#if>import static org.junit.jupiter.api.Assertions.*;

class ${aggregate.name}Test {

    @Test
    void should_instantiate_successfully() {
        var aggregate = new ${aggregate.name}();
        assertNotNull(aggregate);
    }

<#if samples??>
    @Test
    void accepts_what_keeps_its_rules() {
        assertNotNull(${aggregate.name}.of(<#list samples.values as v>${v}<#sep>, </#sep></#list>));
    }

<#list samples.refusals as refusal>
    @Test
    void ${refusal.method}() {
        var refused = assertThrows(${project.packageName}.application.BusinessRuleException.class,
                () -> ${aggregate.name}.of(<#list refusal.values as v>${v}<#sep>, </#sep></#list>));
        assertEquals("${jstr(refusal.message)}", refused.getMessage());
    }

</#list>
</#if>
<#if eventSourced>
<#include "es-replay-tests.ftl">
</#if>
}
