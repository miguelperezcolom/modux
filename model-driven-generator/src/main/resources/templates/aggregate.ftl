<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
<#assign safeFields = aggregate.fields?filter(f -> f.name != "id")>
<#-- the lifecycle's state field and how a state is written / read in Java -->
<#assign lcField = "">
<#if aggregate.lifecycle??><#list safeFields as f><#if f.name == aggregate.lifecycle.stateField><#assign lcField = f></#if></#list></#if>
<#function stateLiteral st><#if lcField?is_hash && lcField.type == "ValueObject"><#if lcField.isEnum><#return lcField.name?cap_first + "." + st><#else><#return "new " + lcField.name?cap_first + "(\"" + st + "\")"></#if><#else><#return "\"" + st + "\""></#if></#function>
<#function stateText target><#if lcField?is_hash && lcField.type == "ValueObject"><#if lcField.isEnum><#return "(" + target + "." + lcField.name + " == null ? null : " + target + "." + lcField.name + ".name())"><#else><#return "(" + target + "." + lcField.name + " == null ? null : String.valueOf(" + target + "." + lcField.name + "))"></#if><#else><#return target + "." + lcField.name></#if></#function>
<#assign hasDate = false><#assign hasTime = false><#assign hasDateTime = false><#assign hasBigDecimal = false>
<#list safeFields as field><#if field.type == "Wrapper"><#if field.primitiveType == "date"><#assign hasDate = true></#if><#if field.primitiveType == "time"><#assign hasTime = true></#if><#if field.primitiveType == "datetime"><#assign hasDateTime = true></#if><#if field.primitiveType == "decimal"><#assign hasBigDecimal = true></#if></#if></#list>
package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case};

<#if hasDate>import java.time.LocalDate;
</#if><#if hasTime>import java.time.LocalTime;
</#if><#if hasDateTime>import java.time.LocalDateTime;
</#if><#if hasBigDecimal>import java.math.BigDecimal;
</#if><#if (aggregate.dateRanges![])?has_content>import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.shared.DateRange;
</#if>import io.mateu.workflow.ddd.AggregateRoot;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.vo.${aggregate.name}Id;
<#list safeFields as field><#if field.type == "ValueObject">import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.aggregates.${aggregate.name?lower_case}.vo.${field.name?cap_first};
</#if></#list>import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@NoArgsConstructor
@AllArgsConstructor
@Getter
public class ${aggregate.name} extends AggregateRoot {

${aggregate.name}Id id;

<#list safeFields as field>
    <#if field.type == "ValueObject">
        ${field.name?cap_first} ${field.name};
    <#elseif field.type == "Entity">
        String ${field.name}Id;
    <#else>
        <#if field.primitiveType == "string" || field.primitiveType == "email" || field.primitiveType == "password" || field.primitiveType == "url" || field.primitiveType == "color" || field.primitiveType == "image" || field.primitiveType == "file" || field.primitiveType == "json">
            String ${field.name};
        <#elseif field.primitiveType == "integer">
            Integer ${field.name};
        <#elseif field.primitiveType == "decimal">
            BigDecimal ${field.name};
        <#elseif field.primitiveType == "bool">
            Boolean ${field.name};
        <#elseif field.primitiveType == "date">
            LocalDate ${field.name};
        <#elseif field.primitiveType == "time">
            LocalTime ${field.name};
        <#elseif field.primitiveType == "datetime">
            LocalDateTime ${field.name};
        <#else>
            String ${field.name};
        </#if>
    </#if>
</#list>
<#if aggregate.versioned!false>

/** Optimistic locking: the version it was read with (null until it is first saved). */
Long version;
</#if>

public static ${aggregate.name} of(
<#list safeFields as field>
    <#if field.type == "ValueObject">
        ${field.name?cap_first} ${field.name}<#sep>,</#sep>
    <#elseif field.type == "Entity">
        String ${field.name}Id<#sep>,</#sep>
    <#else>
        <#if field.primitiveType == "string" || field.primitiveType == "email" || field.primitiveType == "password" || field.primitiveType == "url" || field.primitiveType == "color" || field.primitiveType == "image" || field.primitiveType == "file" || field.primitiveType == "json">
            String ${field.name}<#sep>,</#sep>
        <#elseif field.primitiveType == "integer">
            Integer ${field.name}<#sep>,</#sep>
        <#elseif field.primitiveType == "decimal">
            BigDecimal ${field.name}<#sep>,</#sep>
        <#elseif field.primitiveType == "bool">
            Boolean ${field.name}<#sep>,</#sep>
        <#elseif field.primitiveType == "date">
            LocalDate ${field.name}<#sep>,</#sep>
        <#elseif field.primitiveType == "time">
            LocalTime ${field.name}<#sep>,</#sep>
        <#elseif field.primitiveType == "datetime">
            LocalDateTime ${field.name}<#sep>,</#sep>
        <#else>
            String ${field.name}<#sep>,</#sep>
        </#if>
    </#if>
</#list>
) {
${aggregate.name} p = new ${aggregate.name}();
<#list safeFields as field>
    p.${field.name}<#if field.type == "Entity">Id</#if> = ${field.name}<#if field.type == "Entity">Id</#if>;
</#list>
<#if lcField?is_hash>
// born in its lifecycle's initial state
p.${lcField.name} = ${stateLiteral(aggregate.lifecycle.initialState)};
</#if>
p.checkInvariants();
return p;
}

<#if !(aggregate.behavioural!false)>
public void update(
<#list safeFields as field>
    <#if field.type == "ValueObject">
        ${field.name?cap_first} ${field.name}<#sep>,</#sep>
    <#elseif field.type == "Entity">
        String ${field.name}Id<#sep>,</#sep>
    <#else>
        <#if field.primitiveType == "string" || field.primitiveType == "email" || field.primitiveType == "password" || field.primitiveType == "url" || field.primitiveType == "color" || field.primitiveType == "image" || field.primitiveType == "file" || field.primitiveType == "json">
            String ${field.name}<#sep>,</#sep>
        <#elseif field.primitiveType == "integer">
            Integer ${field.name}<#sep>,</#sep>
        <#elseif field.primitiveType == "decimal">
            BigDecimal ${field.name}<#sep>,</#sep>
        <#elseif field.primitiveType == "bool">
            Boolean ${field.name}<#sep>,</#sep>
        <#elseif field.primitiveType == "date">
            LocalDate ${field.name}<#sep>,</#sep>
        <#elseif field.primitiveType == "time">
            LocalTime ${field.name}<#sep>,</#sep>
        <#elseif field.primitiveType == "datetime">
            LocalDateTime ${field.name}<#sep>,</#sep>
        <#else>
            String ${field.name}<#sep>,</#sep>
        </#if>
    </#if>
</#list>
) {
<#if lcField?is_hash && aggregate.lifecycle.editableStates?has_content>
// only editable while <#list aggregate.lifecycle.editableStates as st>${st}<#sep> or </#sep></#list>: after that, only its operations change it
if (!java.util.Set.of(<#list aggregate.lifecycle.editableStates as st>"${st}"<#sep>, </#sep></#list>).contains(${stateText("this")})) {
    throw ${project.packageName}.application.BusinessRuleException.conflict(
            "${aggregate.name} <#if uiEs>no se puede modificar en estado<#else>cannot be changed in state</#if> " + ${stateText("this")});
}
</#if>
<#list safeFields as field>
    this.${field.name}<#if field.type == "Entity">Id</#if> = ${field.name}<#if field.type == "Entity">Id</#if>;
</#list>
checkInvariants();
}
</#if>

<#list aggregate.operations as operation>
    <#assign operationName = operation.name?uncap_first>
    <#assign operationNameCap = operation.name?cap_first>

    <#if operation.type == "CUSTOM" && (operation.pureTransition!false)>
        /** «${operation.name}»: a lifecycle transition, nothing else. */
        public void ${operationName}() {
        check${operationNameCap}Preconditions();
<@transitionGuard operation/>
<@transitionMove operation/>

        checkInvariants();
        }

    <#elseif operation.type == "CUSTOM">
        <#assign withInput = (operation.hasInput!false)>
        public void ${operationName}(${operationNameCap}${aggregate.name}Operation operation<#if withInput>, ${operationNameCap}${aggregate.name}Operation.Input input</#if>) {
        check${operationNameCap}Preconditions();
<@transitionGuard operation/>

        operation.execute(new Default${aggregate.name}OperationContext()<#if withInput>, input</#if>);
<@transitionMove operation/>

        checkInvariants();
        }

    <#else>
        public void ${operationName}() {
        check${operationNameCap}Preconditions();
<@transitionGuard operation/>

        <#list operation.sets as setting>
            this.${setting.fieldName} = ${setting.value};
        </#list>
<@transitionMove operation/>

        checkInvariants();
        }

    </#if>
    private void check${operationNameCap}Preconditions() {
    <#list ((modeledPreconditions!{})[operation.name])![] as precondition>
    <#if precondition.java??>
        // precondition: ${precondition.text}
        if (!(${precondition.java})) throw ${project.packageName}.application.BusinessRuleException.conflict("${precondition.message}");
    <#else>
        // TODO precondition: ${precondition.text}
    </#if>
    </#list>
    }

</#list>
<#list (aggregate.dateRanges![]) as range>
/** «${range.label}» as one value: from ${range.name}From to ${range.name}To, both included. */
public DateRange get${range.Name}() {
    return DateRange.of(${range.name}From, ${range.name}To);
}

</#list>
<#list (aggregate.moneyFields![]) as amount>
/** «${amount.label}» as one value: the amount in <#if amount.currency?has_content>its currency (${amount.currency})<#else>the default currency</#if>. */
public ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.shared.Money get${amount.Name}Money() {
    return ${amount.name} == null ? null : ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.shared.Money.of(${amount.name}, <#if amount.currency?has_content>${amount.currency}<#else>null</#if>);
}

</#list>
<#if (aggregate.moneyFields![])?has_content>
/** Money (X-07): an empty currency takes the caller's default one, and every amount keeps its currency's scale. */
private void normalizeMoney() {
<#list (aggregate.moneyCurrencies![]) as currency>
    if (this.${currency} == null || this.${currency}.isBlank()) {
        this.${currency} = ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.shared.Currencies.defaultCurrency();
    } else {
        this.${currency} = this.${currency}.trim().toUpperCase();
        if (!${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.shared.Currencies.isKnown(this.${currency})) {
            throw ${project.packageName}.application.BusinessRuleException.invalid("${currency}: <#if uiEs>moneda desconocida<#else>unknown currency</#if> " + this.${currency});
        }
    }
</#list>
<#list aggregate.moneyFields as amount>
    this.${amount.name} = ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.shared.Currencies.round(this.${amount.name}, <#if amount.currency?has_content>this.${amount.currency}<#else>null</#if>);
</#list>
}

</#if>
<#list (aggregate.counters![]) as counter>
/** Whether this row counts in «${counter.projectionName}»<#if counter.when?has_content>: ${counter.when}</#if>. */
public boolean ${counter.countsMethod}() {
    return <#if counter.whenJava?has_content>${counter.whenJava}<#else>true</#if>;
}

</#list>
private void checkInvariants() {
<#if (aggregate.moneyFields![])?has_content>
    normalizeMoney();
</#if>
<#list modeledChecks![] as check>
    // invariant: ${check.expression?replace("\n", " ")}
    if (!(${check.java})) throw ${project.packageName}.application.BusinessRuleException.invalid("${check.message}");
</#list>
<#if aggregate.invariants?has_content>
    // The rest of the business invariants are enforced via the ${aggregate.name}Invariants hook (custom module).
</#if>
}

<#if aggregate.operations?has_content>
private class Default${aggregate.name}OperationContext implements ${aggregate.name}OperationContext {

@Override
public ${aggregate.name}Id id() {
return ${aggregate.name}.this.id;
}

@Override
public void id(${aggregate.name}Id id) {
${aggregate.name}.this.id = id;
}

<#list safeFields as field>
    <#if field.type == "ValueObject">
        @Override
        public ${field.name?cap_first} ${field.name}() {
        return ${aggregate.name}.this.${field.name};
        }

        @Override
        public void ${field.name}(${field.name?cap_first} ${field.name}) {
        ${aggregate.name}.this.${field.name} = ${field.name};
        }

    <#elseif field.type == "Entity">
        @Override
        public String ${field.name}Id() {
        return ${aggregate.name}.this.${field.name}Id;
        }

        @Override
        public void ${field.name}Id(String ${field.name}Id) {
        ${aggregate.name}.this.${field.name}Id = ${field.name}Id;
        }

    <#else>
        <#if field.primitiveType == "string" || field.primitiveType == "email" || field.primitiveType == "password" || field.primitiveType == "url" || field.primitiveType == "color" || field.primitiveType == "image" || field.primitiveType == "file" || field.primitiveType == "json">
            @Override
            public String ${field.name}() {
            return ${aggregate.name}.this.${field.name};
            }

            @Override
            public void ${field.name}(String ${field.name}) {
            ${aggregate.name}.this.${field.name} = ${field.name};
            }

        <#elseif field.primitiveType == "integer">
            @Override
            public Integer ${field.name}() {
            return ${aggregate.name}.this.${field.name};
            }

            @Override
            public void ${field.name}(Integer ${field.name}) {
            ${aggregate.name}.this.${field.name} = ${field.name};
            }

        <#elseif field.primitiveType == "decimal">
            @Override
            public BigDecimal ${field.name}() {
            return ${aggregate.name}.this.${field.name};
            }

            @Override
            public void ${field.name}(BigDecimal ${field.name}) {
            ${aggregate.name}.this.${field.name} = ${field.name};
            }

        <#elseif field.primitiveType == "bool">
            @Override
            public Boolean ${field.name}() {
            return ${aggregate.name}.this.${field.name};
            }

            @Override
            public void ${field.name}(Boolean ${field.name}) {
            ${aggregate.name}.this.${field.name} = ${field.name};
            }

        <#elseif field.primitiveType == "date">
            @Override
            public LocalDate ${field.name}() {
            return ${aggregate.name}.this.${field.name};
            }

            @Override
            public void ${field.name}(LocalDate ${field.name}) {
            ${aggregate.name}.this.${field.name} = ${field.name};
            }

        <#elseif field.primitiveType == "time">
            @Override
            public LocalTime ${field.name}() {
            return ${aggregate.name}.this.${field.name};
            }

            @Override
            public void ${field.name}(LocalTime ${field.name}) {
            ${aggregate.name}.this.${field.name} = ${field.name};
            }

        <#elseif field.primitiveType == "datetime">
            @Override
            public LocalDateTime ${field.name}() {
            return ${aggregate.name}.this.${field.name};
            }

            @Override
            public void ${field.name}(LocalDateTime ${field.name}) {
            ${aggregate.name}.this.${field.name} = ${field.name};
            }

        <#else>
            @Override
            public String ${field.name}() {
            return ${aggregate.name}.this.${field.name};
            }

            @Override
            public void ${field.name}(String ${field.name}) {
            ${aggregate.name}.this.${field.name} = ${field.name};
            }

        </#if>
    </#if>
</#list>
}

</#if>
}
<#macro transitionGuard operation>
<#if lcField?is_hash && (operation.transitions![])?has_content>
        // lifecycle: «${operation.name}» only from <#list operation.transitions as t>${t.from}<#sep>, </#sep></#list>
        var stateBefore = ${stateText("this")};
        if (!java.util.Set.of(<#list operation.transitions as t>"${t.from}"<#sep>, </#sep></#list>).contains(stateBefore)) {
            throw ${project.packageName}.application.BusinessRuleException.conflict(
                    "<#if uiEs>No se puede ${operation.name?uncap_first} en estado<#else>Cannot ${operation.name?uncap_first} in state</#if> " + stateBefore);
        }
</#if>
</#macro>
<#macro transitionMove operation>
<#if lcField?is_hash && (operation.transitions![])?has_content>
        // lifecycle: where «${operation.name}» leaves it
        switch (stateBefore) {
<#list operation.transitions as t>
            case "${t.from}" -> this.${lcField.name} = ${stateLiteral(t.to)};
</#list>
            default -> { }
        }
</#if>
</#macro>
