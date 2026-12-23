<#assign pkg = project.packageName + "." + module.name?lower_case?replace("[^a-z0-9]","",'r')>
<#assign fields = aggregate.fields?filter(f -> f.name != "id")>
<#assign personal = aggregate.personalFields![]>
package ${pkg}.infra.out.persistence;

import ${pkg}.infra.out.history.History;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** What each ${aggregate.name} said before and after every change, field by field. */
@Component
@RequiredArgsConstructor
public class ${aggregate.name}History {

    static final String NAME = "${aggregate.name}";
    /** Personal data: that they changed is written down, never what they said. */
    static final Set<String> PERSONAL = Set.of(<#list personal as p>"${p}"<#sep>, </#sep></#list>);

    final History history;

    /** What a row says now, as text: the entity itself changes when it is saved. */
    public Map<String, String> said(${aggregate.name}Entity entity) {
        var said = new LinkedHashMap<String, String>();
<#list fields as field>
<#if field.children!false>
        said.put("${field.name}", History.rows(${field.childClass}.toJson(entity.get${field.name?cap_first}())));
<#elseif field.type == "Entity">
        said.put("${field.name}", History.text(entity.get${field.name?cap_first}Id()));
<#else>
        said.put("${field.name}", History.text(entity.get${field.name?cap_first}()));
</#if>
</#list>
        return said;
    }

    /** Created, when there was nothing before; otherwise only what is not the same. */
    public void saved(${aggregate.name}Entity now, Map<String, String> before) {
        history.write(NAME, now.getId(), <#if aggregate.scope??>now.scope()<#else>null</#if>, before, said(now), PERSONAL);
    }

    public void deleted(${aggregate.name}Entity gone) {
        history.write(NAME, gone.getId(), <#if aggregate.scope??>gone.scope()<#else>null</#if>, said(gone), null, PERSONAL);
    }
}
