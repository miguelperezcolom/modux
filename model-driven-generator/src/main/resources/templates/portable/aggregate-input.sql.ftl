<#macro scalar value field>
<#if field.type == "integer">
       OR jsonb_typeof(${value} -> '${field.name}') IS DISTINCT FROM 'number'
       OR (${value} ->> '${field.name}') !~ '^-?(0|[1-9][0-9]{0,9})$'
       OR (${value} -> '${field.name}') NOT BETWEEN '-2147483648'::jsonb AND '2147483647'::jsonb
<#elseif field.type == "bool">
       OR jsonb_typeof(${value} -> '${field.name}') IS DISTINCT FROM 'boolean'
<#else>
       OR jsonb_typeof(${value} -> '${field.name}') IS DISTINCT FROM 'string'
       OR (${value} ->> '${field.name}') !~ '[^[:space:]]'
</#if>
</#macro>

<#macro invalidObject value fields depth child=false>
           (CASE WHEN jsonb_typeof(${value}) IS DISTINCT FROM 'object' THEN true
           ELSE ${value} - ARRAY[<#list fields as member>'${member.name}'<#sep>, </#list>]::text[] <> '{}'::jsonb
<@invalidMembers value=value fields=fields depth=depth />
<#if child>
       OR length(${value} ->> 'id') > 256
</#if>
           END)
</#macro>

<#macro invalidMembers value fields depth>
<#list fields as field>
<#if !field.name?matches("[a-zA-Z_][a-zA-Z0-9_]*") || !["integer","bool","string","object","children"]?seq_contains(field.type)>
<#stop "Invalid portable aggregate member">
</#if>
<#local member = "(" + value + " -> '" + field.name + "')">
<#if field.type == "object">
       OR
<@invalidObject value=member fields=field.fields depth=depth+1 />
<#elseif field.type == "children">
<#local alias = "part" + depth?c>
       OR (CASE WHEN jsonb_typeof(${member}) IS DISTINCT FROM 'array' THEN true
               WHEN jsonb_array_length(${member}) NOT BETWEEN 1 AND 100 THEN true
               ELSE EXISTS (
                   SELECT FROM jsonb_array_elements(${member}) AS ${alias}(item)
                   WHERE
<@invalidObject value=alias+".item" fields=field.fields depth=depth+1 child=true />
               ) OR EXISTS (
                   SELECT FROM jsonb_array_elements(${member}) AS ${alias}(item)
                   GROUP BY (${alias}.item ->> 'id') COLLATE "C" HAVING count(*) > 1
               ) END)
<#else>
<@scalar value=value field=field />
</#if>
</#list>
</#macro>

<@invalidMembers value="body" fields=ops[0].inputs depth=0 />
