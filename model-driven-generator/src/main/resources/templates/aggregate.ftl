<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
<#assign safeFields = aggregate.fields?filter(f -> f.name != "id")>
<#-- an optional text of a unique key, emptied, is none: two empty ones are not the same one -->
<#assign keyTexts = []><#list (aggregate.uniqueKeyFinders![]) as key><#list key.fields as f><#if f.javaType == "String"><#assign keyTexts = keyTexts + [f.name]></#if></#list></#list>
<#function given f><#if f.type == "Wrapper" && keyTexts?seq_contains(f.name)><#return f.name + " == null || " + f.name + ".isBlank() ? null : " + f.name></#if><#return f.name + (f.type == "Entity")?then("Id", "")></#function>
<#-- the lifecycle's state field and how a state is written / read in Java -->
<#assign lcField = "">
<#if aggregate.lifecycle??><#list safeFields as f><#if f.name == aggregate.lifecycle.stateField><#assign lcField = f></#if></#list></#if>
<#function stateLiteral st><#if lcField?is_hash && lcField.type == "ValueObject"><#if lcField.isEnum><#return lcField.name?cap_first + "." + st><#else><#return "new " + lcField.name?cap_first + "(\"" + st + "\")"></#if><#else><#return "\"" + st + "\""></#if></#function>
<#-- «comeBack» and «IN_REPAIR», as somebody would say them: what is refused is read by people -->
<#function words name><#return name?replace("([a-z0-9])([A-Z])", "$1 $2", "r")?replace("_", " ")?lower_case></#function>
<#function stateWords state><#return "String.valueOf(" + state + ").toLowerCase(java.util.Locale.ROOT).replace('_', ' ')"></#function>
<#function stateText target><#if lcField?is_hash && lcField.type == "ValueObject"><#if lcField.isEnum><#return "(" + target + "." + lcField.name + " == null ? null : " + target + "." + lcField.name + ".name())"><#else><#return "(" + target + "." + lcField.name + " == null ? null : String.valueOf(" + target + "." + lcField.name + "))"></#if><#else><#return target + "." + lcField.name></#if></#function>
<#-- a status flow defined by data (X-15): the states and/or the allowed moves come from code tables -->
<#assign flow = (aggregate.lifecycle?? && aggregate.lifecycle.flow??)?then(aggregate.lifecycle.flow, "")>
<#assign flowMoves = flow?is_hash && flow.transitions?? && lcField?is_hash>
<#assign flowStates = flow?is_hash && flow.states?? && lcField?is_hash>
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

<#if aggregate.announces!false>
    /** The events its operations have announced since it was loaded. */
    @Getter(lombok.AccessLevel.NONE)
    private final transient java.util.Set<String> announced = new java.util.HashSet<>();

    /** Whether an operation went through the step that announces this event. */
    public boolean announced(String event) {
        return announced.contains(event);
    }

</#if>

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
    p.${field.name}<#if field.type == "Entity">Id</#if> = ${given(field)};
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
// only editable while <#list aggregate.lifecycle.editableStates as st>${javaComment(st)}<#sep> or </#sep></#list>: after that, only its operations change it
if (!java.util.Set.of(<#list aggregate.lifecycle.editableStates as st>"${jstr(st)}"<#sep>, </#sep></#list>).contains(String.valueOf(${stateText("this")}))) {
    throw ${project.packageName}.application.BusinessRuleException.conflict(
            "<#if uiEs>No se puede modificar: ${jstr(words(aggregate.name))} en estado «<#else>Cannot change it: the ${jstr(words(aggregate.name))} is </#if>" + ${stateWords(stateText("this"))}<#if uiEs> + "»"</#if>);
}
</#if>
<#if flowMoves>
var flowFrom = ${stateText("this")};
</#if>
<#list safeFields as field>
    this.${field.name}<#if field.type == "Entity">Id</#if> = ${given(field)};
</#list>
<#if flowMoves>
checkFlow(flowFrom);
</#if>
checkInvariants();
}
</#if>

<#list aggregate.operations as operation>
    <#assign operationName = operation.name?uncap_first>
    <#assign operationNameCap = operation.name?cap_first>

    <#if operation.type == "CUSTOM" && (operation.pureTransition!false)>
        /** «${javaComment(operation.name)}»: a lifecycle transition, nothing else. */
        public void ${operationName}() {
        check${operationNameCap}Preconditions();
<@flowStart/>
<@transitionGuard operation/>
<@transitionMove operation/>
<@flowEnd/>

        checkInvariants();
        }

    <#elseif operation.type == "CUSTOM">
        <#assign withInput = (operation.hasInput!false)>
        public void ${operationName}(${operationNameCap}${aggregate.name}Operation operation<#if withInput>, ${operationNameCap}${aggregate.name}Operation.Input input</#if>) {
        check${operationNameCap}Preconditions();
<@flowStart/>
<@transitionGuard operation/>

        operation.execute(new Default${aggregate.name}OperationContext()<#if withInput>, input</#if>);
<#if withInput && (operation.flowTarget!"")?has_content && lcField?is_hash && lcField.type != "ValueObject">
        // the generic change of status: to the state the input names, if the flow allows it
        this.${lcField.name} = input.${operation.flowTarget}() == null ? null : String.valueOf(input.${operation.flowTarget}()).trim();
</#if>
<@transitionMove operation/>
<@flowEnd/>

        checkInvariants();
        }

    <#else>
        public void ${operationName}() {
        check${operationNameCap}Preconditions();
<@flowStart/>
<@transitionGuard operation/>

        <#list operation.sets as setting>
            this.${setting.fieldName} = ${setting.value};
        </#list>
<@transitionMove operation/>
<@flowEnd/>

        checkInvariants();
        }

    </#if>
    private void check${operationNameCap}Preconditions() {
    <#list ((modeledPreconditions!{})[operation.name])![] as precondition>
    <#if precondition.java??>
        // precondition: ${javaComment(precondition.text)}
        if (!(${precondition.java})) throw ${project.packageName}.application.BusinessRuleException.conflict("${jstr(precondition.message)}");
    <#else>
        // TODO precondition: ${javaComment(precondition.text)}
    </#if>
    </#list>
    }

</#list>
<#list (aggregate.dateRanges![]) as range>
/** «${javaComment(range.label)}» as one value: from ${javaComment(range.name)}From to ${javaComment(range.name)}To, both included. */
public DateRange get${range.Name}() {
    return DateRange.of(${range.name}From, ${range.name}To);
}

</#list>
<#list (aggregate.moneyFields![]) as amount>
/** «${javaComment(amount.label)}» as one value: the amount in <#if amount.currency?has_content>its currency (${javaComment(amount.currency)})<#else>the default currency</#if>. */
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
        this.${currency} = this.${currency}.trim().toUpperCase(java.util.Locale.ROOT);
        if (!${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.shared.Currencies.isKnown(this.${currency})) {
            throw ${project.packageName}.application.BusinessRuleException.invalid("${jstr(currency)}: <#if uiEs>moneda desconocida<#else>unknown currency</#if> " + this.${currency});
        }
    }
</#list>
<#list aggregate.moneyFields as amount>
    this.${amount.name} = ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.domain.shared.Currencies.round(this.${amount.name}, <#if amount.currency?has_content>this.${amount.currency}<#else>null</#if>);
</#list>
}

</#if>
<#list (aggregate.counters![]) as counter>
/** Whether this row counts in «${javaComment(counter.projectionName)}»<#if counter.when?has_content>: ${javaComment(counter.when)}</#if>. */
public boolean ${counter.countsMethod}() {
    return <#if counter.whenJava?has_content>${counter.whenJava}<#else>true</#if>;
}

</#list>
<#if flowMoves>
/** A change of ${lcField.name} must be one of the active moves of «${flow.transitions.name}» (X-15). */
private void checkFlow(String from) {
    var to = ${stateText("this")};
    if (!java.util.Objects.equals(from, to) && !${flow.className}.allowed(from, to)) {
        throw ${project.packageName}.application.BusinessRuleException.conflict(
                "${aggregate.name} <#if uiEs>no puede pasar de<#else>cannot go from</#if> " + from + " <#if uiEs>a<#else>to</#if> " + to);
    }
}

</#if>
<#list aggregate.numbers![] as number>
<#list safeFields?filter(f -> f.name == number.name) as f>
/** The number the system gives it when it is saved for the first time. */
public void take${f.name?cap_first}(<#if f.primitiveType == "integer">Integer<#else>String</#if> ${f.name}) {
    this.${f.name} = ${f.name};
<#if (aggregate.computedFields![])?has_content>
    compute();
</#if>
}

</#list>
</#list>
<#if (aggregate.computedFields![])?has_content>
/** What nobody types: worked out from the rest, each one after those it needs. */
public void compute() {
<#list aggregate.computedFields as c>
    // ${c.expression?replace("\n", " ")}
    this.${c.name} = ${c.java};
</#list>
}

</#if>
private void checkInvariants() {
<#if (aggregate.computedFields![])?has_content>
<#if (aggregate.moneyFields![])?has_content>
    normalizeMoney();
</#if>
    compute();
</#if>
<#if (aggregate.moneyFields![])?has_content>
    normalizeMoney();
</#if>
<#if flowStates>
    // ${lcField.name} is one of the active states of «${flow.states.name}» (X-15)
    if (${stateText("this")} != null && !${flow.className}.isState(${stateText("this")})) {
        throw ${project.packageName}.application.BusinessRuleException.invalid(
                "${lcField.name}: " + ${stateText("this")} + " <#if uiEs>no es un estado<#else>is not a state</#if>");
    }
</#if>
<#list modeledChecks![] as check>
    // invariant: ${javaComment(check.expression?replace("\n", " "))}
    if (!(${check.java})) throw ${project.packageName}.application.BusinessRuleException.invalid("${jstr(check.message)}");
</#list>
<#if aggregate.invariants?has_content>
    // The rest of the business invariants are enforced via the ${javaComment(aggregate.name)}Invariants hook (custom module).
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

<#if aggregate.announces!false>
    @Override
    public void announce(String event) {
        ${aggregate.name}.this.announced.add(event);
    }

</#if>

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
        // lifecycle: «${javaComment(operation.name)}» only from <#list operation.transitions as t>${javaComment(t.from)}<#sep>, </#sep></#list>
        var stateBefore = ${stateText("this")};
        if (!java.util.Set.of(<#list operation.transitions as t>"${jstr(t.from)}"<#sep>, </#sep></#list>).contains(stateBefore)) {
            throw ${project.packageName}.application.BusinessRuleException.conflict(
                    "<#if uiEs>No se puede ${jstr(words(operation.name))}: ${jstr(words(aggregate.name))} en estado «<#else>Cannot ${jstr(words(operation.name))}: the ${jstr(words(aggregate.name))} is </#if>" + ${stateWords("stateBefore")}<#if uiEs> + "»"</#if>);
        }
</#if>
</#macro>
<#macro transitionMove operation>
<#if lcField?is_hash && (operation.transitions![])?has_content>
        // lifecycle: where «${javaComment(operation.name)}» leaves it<#if (operation.transitions?filter(t -> t.targets?size gt 1 || !t.open))?has_content> (the first transition whose guard holds)</#if>
        switch (stateBefore) {
<#list operation.transitions as t>
<#if t.targets?size == 1 && t.open>
            case "${jstr(t.from)}" -> this.${lcField.name} = ${stateLiteral(t.to)};
<#else>
            case "${jstr(t.from)}" -> {
<#list t.targets as tg>
<#if tg.guardJava?has_content>
                <#if tg?index gt 0>} else </#if>if (${tg.guardJava}) { // guard: ${javaComment(tg.guard)}
                    this.${lcField.name} = ${stateLiteral(tg.to)};
<#else>
                <#if tg?index gt 0>} else {<#else>{</#if>
                    this.${lcField.name} = ${stateLiteral(tg.to)};
</#if>
</#list>
<#if !t.open>
                } else {
                    throw ${project.packageName}.application.BusinessRuleException.conflict(
                            "<#if uiEs>No se puede ${words(operation.name)}: ${words(aggregate.name)} en estado «${words(t.from)}» (requiere ${t.message?replace("; ", ", o ")})<#else>Cannot ${words(operation.name)}: the ${words(aggregate.name)} is ${words(t.from)} (requires ${t.message?replace("; ", ", or ")})</#if>");
</#if>
                }
            }
</#if>
</#list>
            default -> { }
        }
</#if>
</#macro>
<#macro flowStart>
<#if flowMoves>
        var flowFrom = ${stateText("this")};
</#if>
</#macro>
<#macro flowEnd>
<#if flowMoves>
        checkFlow(flowFrom);
</#if>
</#macro>
