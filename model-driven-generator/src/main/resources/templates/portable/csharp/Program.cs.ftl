<#assign types = {"string":"string", "integer":"int", "bool":"bool"}>
<#macro recordFields fields owner=""><#list fields as field>[property: JsonRequired] <#if field.type == "children">${owner}_${field.name}[]<#elseif field.type == "object">${owner}_${field.name}<#else>${types[field.type]}</#if> @${field.name}<#sep>, </#sep></#list></#macro>
<#macro nestedRecords fields owner>
<#list fields as field>
<#if field.type == "children" || field.type == "object">
<#local path = owner + "_" + field.name>
<@nestedRecords fields=field.fields owner=path/>
public sealed record ${path}(<@recordFields fields=field.fields owner=path/>) {
    public override string ToString() => GetType().Name + "[redacted]";
    public static bool IsValid(${path}? item) =>
        item is not null<#list field.fields as part><#if part.type == "object">
        && ${path}_${part.name}.IsValid(item.@${part.name})<#elseif part.type == "children">
        && item.@${part.name} is { Length: >= 1 and <= 100 }
        && item.@${part.name}.All(${path}_${part.name}.IsValid)
        && item.@${part.name}.Select(row => row.@id).Distinct().Count() == item.@${part.name}.Length<#elseif part.type == "string">
        && !string.IsNullOrWhiteSpace(item.@${part.name}) && !item.@${part.name}.Contains((char)0)</#if></#list>;
}
</#if>
</#list>
</#macro>
using System.Text.Json.Serialization;
<#if durable??>
using System.Text.Json;
using Npgsql;
</#if>

var builder = WebApplication.CreateBuilder(args);
builder.Services.ConfigureHttpJsonOptions(options => {
    options.SerializerOptions.PropertyNameCaseInsensitive = false;
    options.SerializerOptions.NumberHandling = JsonNumberHandling.Strict;
    options.SerializerOptions.UnmappedMemberHandling = JsonUnmappedMemberHandling.Disallow;
});
<#if protectedApi>
var access = new ModuxAccess();
</#if>
var app = builder.Build();
app.Use(async (context, next) =>
{
    context.Response.Headers.CacheControl = "no-store";
    await next();
});
<#list ops as operation>

app.MapPost("${operation.route}", <#if operation.durable?? || operation.access?has_content>async Task<IResult><#else>IResult</#if> (${operation.name}Request request<#if operation.access?has_content>, HttpContext http</#if>) =>
{
<#list operation.inputs as field>
<#if field.type == "string">
    if (string.IsNullOrWhiteSpace(request.@${field.name})<#if operation.durable??> || request.@${field.name}.Contains((char)0)</#if>) return Results.BadRequest();
<#elseif field.type == "object">
    if (!${operation.name}_${field.name}.IsValid(request.@${field.name})) return Results.BadRequest();
<#elseif field.type == "children">
    if (request.@${field.name} is not { Length: >= 1 and <= 100 }
        || !request.@${field.name}.All(${operation.name}_${field.name}.IsValid)
        || request.@${field.name}.Select(item => item.@id).Distinct().Count() != request.@${field.name}.Length)
        return Results.BadRequest();
</#if>
</#list>
<#if operation.access?has_content>
    var rejection = await access.Rejection(http, "${operation.access.context}", "${operation.access.permission}",
        <#if operation.access.scopeField == "*">null<#else>request.@${operation.access.scopeField}</#if>);
    if (rejection != null) return rejection;
</#if>
<#if operation.durable??>
    static string Setting(string name) =>
        Environment.GetEnvironmentVariable(name) is string s && !string.IsNullOrWhiteSpace(s)
            ? s : throw new InvalidOperationException();
    ${operation.name}Response response;
    try
    {
        if (Setting("PGHOST") != "127.0.0.1") throw new InvalidOperationException();
        var connectionString = new NpgsqlConnectionStringBuilder
        {
            Host = "127.0.0.1",
            Port = int.Parse(Setting("PGPORT")),
            Database = Setting("PGDATABASE"),
            Username = Setting("PGUSER"),
            Password = Setting("PGPASSWORD"),
            Timeout = 5,
            CommandTimeout = 10
        };
<#if operation.rule!false>
        int ruleStatus = 200;
        try
        {
            var candidate = JsonSerializer.SerializeToElement(request);
            foreach (var ruleId in new[] { <#list operation.ruleNames as id>"${id?j_string}"<#sep>, </#sep></#list> })
            {
                var decision = ${operation.name}Rules.Check(ruleId, candidate);
                if (decision != true)
                {
                    ruleStatus = decision is null ? 501 : 422;
                    break;
                }
            }
        }
        catch (Exception)
        {
            ruleStatus = 500;
        }
</#if>
        await using var connection = new NpgsqlConnection(connectionString.ConnectionString);
        await connection.OpenAsync();
        await using var command = new NpgsqlCommand("SELECT ${durable.namespace}.submit<#if operation.rule!false>_checked</#if>(CAST($1 AS jsonb), '${durable.contract}'<#if operation.rule!false>, $2</#if>)::text", connection);
        command.Parameters.AddWithValue(JsonSerializer.Serialize(request));
<#if operation.rule!false>
        command.Parameters.AddWithValue(ruleStatus);
        var value = await command.ExecuteScalarAsync();
        if (value is DBNull && ruleStatus != 200)
        {
            var detail = ruleStatus == 501 ? "Rule not implemented" :
                ruleStatus == 422 ? "Rule rejected" : "Rule evaluation failed";
            return Results.Json(new { detail }, statusCode: ruleStatus);
        }
        var json = (string?)value ?? throw new InvalidOperationException();
<#else>
        var json = (string?)await command.ExecuteScalarAsync() ?? throw new InvalidOperationException();
</#if>
        response = JsonSerializer.Deserialize<${operation.name}Response>(json, new JsonSerializerOptions
        {
            UnmappedMemberHandling = JsonUnmappedMemberHandling.Disallow
        }) ?? throw new InvalidOperationException();
        if (response.id != request.id || response.status is not ("accepted" or "pending" or "conflict" or "invalid"))
            throw new InvalidOperationException();
    }
    catch (Exception)
    {
        return Results.Json(new { detail = "Persistence unavailable" }, statusCode: 500);
    }
<#elseif operation.custom>
    static IResult InvalidResponse() => Results.Json(new { detail = "Invalid custom response" }, statusCode: 500);
    ${operation.name}Response? response;
    try
    {
        response = ${operation.name}Hook.Handle(request);
    }
    catch (Exception)
    {
        return InvalidResponse();
    }
    if (response is null) return Results.StatusCode(501);
<#list operation.outputs as field>
<#if field.type == "string">
    if (response.@${field.name} is null) return InvalidResponse();
</#if>
</#list>
<#else>
    var response = new ${operation.name}Response(
<#list operation.bindings as binding>
        <#if binding.template>"${jstr(binding.prefix)}" + request.@${binding.source} + "${jstr(binding.suffix)}"<#else>request.@${binding.source}</#if><#sep>,</#sep>
</#list>
    );
</#if>
    return Results.Ok(response);
});
<#if (durable.childEdits)!false>
<#include "edit.cs.ftl">
</#if>
</#list>
var port = int.Parse(Environment.GetEnvironmentVariable("PORT") ?? "${port}");
app.Run($"http://127.0.0.1:{port}");

<#list ops as operation>
<@nestedRecords fields=operation.inputs owner=operation.name/>
public record ${operation.name}Request(<@recordFields fields=operation.inputs owner=operation.name/>) {
    public override string ToString() => GetType().Name + "[redacted]";
}
public sealed record ${operation.name}Response(<@recordFields fields=operation.outputs/>) {
    public override string ToString() => GetType().Name + "[redacted]";
}
</#list>
