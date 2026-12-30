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

<#macro invalidObject value fields child=false>
           (CASE WHEN jsonb_typeof(${value}) IS DISTINCT FROM 'object' THEN true
           ELSE ${value} - ARRAY[<#list fields as member>'${member.name}'<#sep>, </#list>]::text[] <> '{}'::jsonb
<#list fields as member>
<@scalar value=value field=member />
</#list>
<#if child>
       OR length(${value} ->> 'id') > 256
</#if>
           END)
</#macro>

<#list ops[0].inputs as field>
<#if field.type == "object" || field.type == "children">
<#list field.fields as member>
<#if !member.name?matches("[a-zA-Z_][a-zA-Z0-9_]*") || !["integer","bool","string"]?seq_contains(member.type)>
<#stop "Invalid portable aggregate member">
</#if>
</#list>
<#if field.type == "object">
       OR
<@invalidObject value="(body -> '${field.name}')" fields=field.fields />
<#else>
       OR (CASE WHEN jsonb_typeof(body -> '${field.name}') IS DISTINCT FROM 'array' THEN true
               WHEN jsonb_array_length(body -> '${field.name}') NOT BETWEEN 1 AND 100 THEN true
               ELSE EXISTS (
                   SELECT FROM jsonb_array_elements(body -> '${field.name}') AS part(item)
                   WHERE
<@invalidObject value="part.item" fields=field.fields child=true />
               ) OR EXISTS (
                   SELECT FROM jsonb_array_elements(body -> '${field.name}') AS part(item)
                   GROUP BY (part.item ->> 'id') COLLATE "C" HAVING count(*) > 1
               ) END)
</#if>
<#else>
<@scalar value="body" field=field />
</#if>
</#list>
