<#-- The body the model says: real control flow; what it does not say is a hook, a method below. -->
<#macro exec steps indent>
<#list steps as s>
<#if s.render == "precondition">
${indent}if (!(${s.java})) throw ${project.packageName}.application.BusinessRuleException.conflict("${s.message}");
<#elseif s.render == "if">
${indent}if (${s.java}) {
<@exec steps=(s.then![]) indent=indent + "    "/>
<#if s.elseBranch??>
${indent}} else {
<@exec steps=s.elseBranch indent=indent + "    "/>
</#if>
${indent}}
<#elseif s.render == "foreach">
<#if s.items??>
${indent}var ${s.items} = <#if s.removes!false>new java.util.ArrayList<>(${s.java})<#else>${s.java}</#if>;
</#if>
${indent}for (var ${s.itemVar} : <#if s.removes!false>java.util.List.copyOf(${s.items})<#else>${s.items!s.java}</#if>) {
<@exec steps=(s.body![]) indent=indent + "    "/>
${indent}}
<#else>
<#list s.java?split("\n") as line>
${indent}${line}
</#list>
</#if>
</#list>
</#macro>
<#function jtype f>
<#if f.basicType?? && f.basicType>
<#if f.type == "integer"><#return "Integer">
<#elseif f.type == "number" || f.type == "money"><#return "java.math.BigDecimal">
<#elseif f.type == "bool"><#return "Boolean">
<#elseif f.type == "date"><#return "java.time.LocalDate">
<#elseif f.type == "time"><#return "java.time.LocalTime">
<#elseif f.type == "dateTime"><#return "java.time.LocalDateTime">
<#else><#return "String"></#if>
</#if>
<#return "String">
</#function>
