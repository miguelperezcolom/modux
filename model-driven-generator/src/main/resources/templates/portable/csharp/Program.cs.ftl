<#assign types = {"string":"string", "integer":"int", "bool":"bool"}>
<#macro recordFields fields><#list fields as field>[property: JsonRequired] ${types[field.type]} @${field.name}<#sep>, </#sep></#list></#macro>
using System.Text.Json.Serialization;

var builder = WebApplication.CreateBuilder(args);
builder.Services.ConfigureHttpJsonOptions(options => {
    options.SerializerOptions.PropertyNameCaseInsensitive = false;
    options.SerializerOptions.NumberHandling = JsonNumberHandling.Strict;
    options.SerializerOptions.UnmappedMemberHandling = JsonUnmappedMemberHandling.Disallow;
});
var app = builder.Build();
app.Use(async (context, next) =>
{
    context.Response.Headers.CacheControl = "no-store";
    await next();
});
<#list ops as operation>

app.MapPost("${operation.route}", IResult (${operation.name}Request request) =>
{
<#list operation.inputs as field>
<#if field.type == "string">
    if (string.IsNullOrWhiteSpace(request.@${field.name})) return Results.BadRequest();
</#if>
</#list>
<#if operation.custom>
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
</#list>
var port = int.Parse(Environment.GetEnvironmentVariable("PORT") ?? "${port}");
app.Run($"http://127.0.0.1:{port}");

<#list ops as operation>
public record ${operation.name}Request(<@recordFields fields=operation.inputs/>) {
    public override string ToString() => GetType().Name + "[redacted]";
}
public sealed record ${operation.name}Response(<@recordFields fields=operation.outputs/>) {
    public override string ToString() => GetType().Name + "[redacted]";
}
</#list>
