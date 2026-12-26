<#assign uiEs = ((project.defaultLocale!"")?has_content?then(project.defaultLocale!"", (project.locales![])?has_content?then((project.locales![""])[0], "")))?lower_case?starts_with("es")>
package ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.infra.in.ui.pages.${aggregate.name?lower_case};
<#assign safeFields = aggregate.fields?filter(f -> f.name != "id")>
<#assign enumPackage = project.packageName + "." + module.name?lower_case?replace("[^a-z0-9]","",'r') + ".domain.aggregates." + aggregate.name?lower_case + ".vo.">
<#macro lookup field><#if lookups?? && lookups[field.name]??><#assign sup = lookups[field.name].suppliers>@io.mateu.uidl.annotations.Lookup(search = ${sup}IdOptionsSupplier.class, label = ${sup}IdLabelSupplier.class)</#if></#macro>
<#function isGrid field><#return (field.primitiveType!"") == "json" && field.gridClass??></#function>
<#assign hasGrids = false><#list safeFields as field><#if isGrid(field)><#assign hasGrids = true></#if></#list>
<#assign parts = heldParts!{}>
<#macro commandArg field><#if parts[field.name]??><#if field.mandatory>needed("${((field.label!"")?has_content?then(field.label, field.name))?j_string}", </#if>whole(<#list parts[field.name] as part>"${part.name}", ${part.field}<#sep>, </#sep></#list>)<#if field.mandatory>)</#if><#elseif isGrid(field)>toJson(${field.name})<#elseif field.isEnum>${field.name} != null ? ${field.name}.name() : null<#else>${field.name}<#if field.type == "Entity">Id</#if></#if></#macro>

<#if hasGrids>
import com.fasterxml.jackson.databind.ObjectMapper;
import io.mateu.uidl.annotations.InlineEditing;
import io.mateu.uidl.annotations.Stereotype;
import io.mateu.uidl.data.FieldStereotype;
import java.util.ArrayList;
import java.util.List;
</#if>
import io.mateu.uidl.annotations.HiddenInCreate;
import io.mateu.uidl.annotations.ReadOnly;
import io.mateu.uidl.interfaces.HttpRequest;
import io.mateu.uidl.interfaces.Identifiable;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.query.dto.${aggregate.name}Dto;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.usecases.${aggregate.name?lower_case}.create.Create${aggregate.name}Command;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.usecases.${aggregate.name?lower_case}.create.Create${aggregate.name}UseCase;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.usecases.${aggregate.name?lower_case}.update.Update${aggregate.name}Command;
import ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.application.usecases.${aggregate.name?lower_case}.update.Update${aggregate.name}UseCase;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Service;

<#assign hasDate = false><#assign hasTime = false><#assign hasDateTime = false><#assign hasBigDecimal = false><#list safeFields as field><#if field.type == "Wrapper"><#if field.primitiveType == "date"><#assign hasDate = true></#if><#if field.primitiveType == "time"><#assign hasTime = true></#if><#if field.primitiveType == "datetime"><#assign hasDateTime = true></#if><#if field.primitiveType == "decimal"><#assign hasBigDecimal = true></#if></#if></#list>
<#if hasDate>import java.time.LocalDate;
</#if><#if hasTime>import java.time.LocalTime;
</#if><#if hasDateTime>import java.time.LocalDateTime;
</#if><#if hasBigDecimal>import java.math.BigDecimal;
</#if>@Service
@Scope("prototype")
@RequiredArgsConstructor
<#assign conditioned = safeFields?filter(f -> f.visibleWhenJava?? || f.requiredWhenJava??)>
<#-- who may open it: a second line of defence; each read and each use case checks its own roles -->
<#if (aggregate.queryRoles![])?has_content>
@io.mateu.uidl.annotations.EyesOnly(roles = {<#list aggregate.queryRoles as role>"${jstr(role)}"<#sep>, </#sep></#list>})
</#if>
public class ${aggregate.name}ViewModel implements Identifiable<#if conditioned?has_content>, io.mateu.uidl.interfaces.RuleSupplier</#if> {
<#if conditioned?has_content>

    /** Fields shown or required by feature switches (X-06), decided for the caller when the form is built. */
    @Override
    public java.util.List<io.mateu.uidl.data.Rule> rules() {
        var rules = new java.util.ArrayList<io.mateu.uidl.data.Rule>();
<#list conditioned as field>
<#if field.visibleWhenJava??>
        rules.add(featureRule("${field.name}", io.mateu.uidl.data.RuleFieldAttribute.hidden, !(${field.visibleWhenJava})));
</#if>
<#if field.requiredWhenJava??>
        rules.add(featureRule("${field.name}", io.mateu.uidl.data.RuleFieldAttribute.required, ${field.requiredWhenJava}));
</#if>
</#list>
        return rules;
    }

    private static io.mateu.uidl.data.Rule featureRule(String field, io.mateu.uidl.data.RuleFieldAttribute attribute, boolean value) {
        return io.mateu.uidl.data.Rule.builder()
                .filter("true")
                .action(io.mateu.uidl.data.RuleAction.SetDataValue)
                .fieldName(field)
                .fieldAttribute(attribute)
                .expression(String.valueOf(value))
                .result(io.mateu.uidl.data.RuleResult.Continue)
                .build();
    }
</#if>

    @HiddenInCreate
    @ReadOnly
    String id;
<#if aggregate.versioned!false>

    /** The version the form was loaded with, sent back on save (optimistic locking). */
    @io.mateu.uidl.annotations.Hidden
    Long version;
</#if>

<#list safeFields as field>
    <#if parts[field.name]??>
    <#list parts[field.name] as part>
    <#if field.readonly>
    @ReadOnly
    </#if>
    @io.mateu.uidl.annotations.Label(${part.label})
    ${part.javaType} ${part.field};

    </#list>
    <#continue>
    </#if>
    <#if field.readonly>
    @ReadOnly
    </#if>
    <#if field.mandatory>
    <#if !field.isEnum && (field.type == "Entity" || field.type == "ValueObject" || (field.primitiveType!"string") == "string")>@NotEmpty<#else>@NotNull</#if>
    </#if>
    <#list field.constraints![] as constraint>
    ${constraint}
    </#list>
    <#if field.label?has_content>
    @io.mateu.uidl.annotations.Label("${jstr(field.label)}")
    </#if>
    <#if isGrid(field)>
    @InlineEditing
    @Stereotype(FieldStereotype.grid)
    List<${field.gridClass}> ${field.name} = new ArrayList<>();

    <#continue>
    <#elseif field.content??>
    @io.mateu.uidl.annotations.FileUpload(storage = "${field.content.typeId}"<#if field.content.accept?has_content>, accept = "${field.content.accept?j_string}"</#if><#if field.content.maxBytes??>, maxBytes = ${field.content.maxBytes?c}L</#if>)
    <#elseif field.stereotype?? && field.stereotype?has_content>
    @io.mateu.uidl.annotations.Stereotype(io.mateu.uidl.data.FieldStereotype.${field.stereotype})
    <#elseif (field.primitiveType!"") == "json">
    @io.mateu.uidl.annotations.Stereotype(io.mateu.uidl.data.FieldStereotype.textarea)
    <#elseif field.money!false>
    <#-- money reads as money (two decimals, the UI's grouping) on the detail, not as a bare 40 -->
    @io.mateu.uidl.annotations.Stereotype(io.mateu.uidl.data.FieldStereotype.money)
    </#if>
    <#if lookups?? && lookups[field.name]??>
    <@lookup field/>

    </#if>
    <#if field.isEnum>
    ${enumPackage}${field.name?cap_first} ${field.name};
    <#elseif field.type == "ValueObject" || field.type == "Entity">
    String ${field.name}<#if field.type == "Entity">Id</#if>;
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
    final Create${aggregate.name}UseCase create${aggregate.name}UseCase;
    final Update${aggregate.name}UseCase update${aggregate.name}UseCase;
<#if hasGrids || parts?has_content>
    final com.fasterxml.jackson.databind.ObjectMapper objectMapper;
</#if>
<#if parts?has_content>

    /** What was typed field by field, as the JSON the command takes; null when nothing was. */
    private String whole(Object... namesAndValues) {
        var whole = new java.util.LinkedHashMap<String, Object>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            var value = namesAndValues[i + 1];
            if (value == null || value instanceof String text && text.isBlank()) continue;
            whole.put((String) namesAndValues[i], value instanceof java.time.temporal.Temporal ? value.toString() : value);
        }
        return whole.isEmpty() ? null : objectMapper.valueToTree(whole).toString();
    }

    /** And back: each part of what is stored. */
    private <T> T part(String json, String name, java.util.function.Function<String, T> read) {
        if (json == null || json.isBlank()) return null;
        try {
            var value = objectMapper.readTree(json).path(name);
            var text = value.isValueNode() ? value.asText() : value.toString();
            return value.isMissingNode() || value.isNull() || text.isBlank() ? null : read.apply(text);
        } catch (Exception e) {
            return null;
        }
    }
<#if safeFields?filter(f -> f.mandatory && parts[f.name]??)?has_content>

    private static String needed(String what, String value) {
        if (value == null) throw new IllegalArgumentException("<#if uiEs>Faltan datos obligatorios<#else>Missing required fields</#if>: " + what);
        return value;
    }
</#if>
</#if>
<#if hasGrids>

    private String toJson(List<?> rows) {
        try {
            return objectMapper.writeValueAsString(rows != null ? rows : List.of());
        } catch (Exception e) {
            throw new IllegalArgumentException("<#if uiEs>Filas no válidas<#else>Invalid rows</#if>", e);
        }
    }

    private <T> List<T> fromJson(String json, Class<T> rowClass) {
        if (json == null || json.isBlank()) return new ArrayList<>();
        try {
            return new ArrayList<>(objectMapper.readValue(json,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, rowClass)));
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }
</#if>

    public String create(HttpRequest httpRequest) {
        return create${aggregate.name}UseCase.handle(new Create${aggregate.name}Command(
<#list safeFields as field>
                <@commandArg field/><#sep>,</#sep>
</#list>
        ));
    }

    public void save(HttpRequest httpRequest) {
        update${aggregate.name}UseCase.handle(new Update${aggregate.name}Command(
                id<#if safeFields?has_content>,</#if>
<#list safeFields as field>
                <@commandArg field/><#sep>,</#sep>
</#list><#if aggregate.versioned!false>,
                version</#if>
        ));
    }

    @Override
    public String id() {
        return id;
    }

    public ${aggregate.name}ViewModel load(${aggregate.name}Dto dto) {
        id = dto.id();
<#if aggregate.versioned!false>
        version = dto.version();
</#if>
<#list safeFields as field>
        <#if parts[field.name]??>
        <#list parts[field.name] as part>
        ${part.field} = part(dto.${field.name}(), "${part.name}", ${part.read});
        </#list>
        <#elseif isGrid(field)>
        ${field.name} = fromJson(dto.${field.name}(), ${field.gridClass}.class);
        <#elseif field.isEnum>
        ${field.name} = dto.${field.name}() != null ? ${enumPackage}${field.name?cap_first}.valueOf(dto.${field.name}()) : null;
        <#elseif field.content??>
        ${field.name} = ${project.packageName}.${module.name?lower_case?replace("[^a-z0-9]","",'r')}.infra.in.ui.${module.name?lower_case?replace("[^a-z0-9]","",'r')?cap_first}ContentUploads.shown(dto.${field.name}());
        <#else>
        ${field.name}<#if field.type == "Entity">Id</#if> = dto.${field.name}<#if field.type == "Entity">Id</#if>();
        </#if>
</#list>
        return this;
    }

    @Override
    public String toString() {
        return id != null ? String.valueOf(<#if safeFields?has_content && !(parts[safeFields?first.name]??)>${safeFields?first.name}<#else>id</#if>) : "New ${jstr(aggregate.name)}";
    }

}
