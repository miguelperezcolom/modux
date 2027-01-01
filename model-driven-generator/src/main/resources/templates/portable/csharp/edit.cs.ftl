
app.MapPatch("${operation.route}", async Task<IResult> (JsonElement edit<#if operation.access?has_content>, HttpContext http</#if>) =>
{
    if (edit.ValueKind != JsonValueKind.Object || !edit.TryGetProperty("id", out var id)
        || id.ValueKind != JsonValueKind.String) return Results.BadRequest();
<#if operation.access?has_content>
    if (!edit.TryGetProperty("tenant", out var tenant) || tenant.ValueKind != JsonValueKind.String)
        return Results.BadRequest();
    var rejection = await access.Rejection(http, "${operation.access.context}", "${operation.access.permission}", tenant.GetString());
    if (rejection != null) return rejection;
</#if>
    try
    {
        static string Setting(string name) =>
            Environment.GetEnvironmentVariable(name) is string s && !string.IsNullOrWhiteSpace(s)
                ? s : throw new InvalidOperationException();
        if (Setting("PGHOST") != "127.0.0.1") throw new InvalidOperationException();
        var config = new NpgsqlConnectionStringBuilder
        {
            Host = "127.0.0.1",
            Port = int.Parse(Setting("PGPORT")),
            Database = Setting("PGDATABASE"),
            Username = Setting("PGUSER"),
            Password = Setting("PGPASSWORD"),
            Timeout = 5,
            CommandTimeout = 10
        };
        await using var connection = new NpgsqlConnection(config.ConnectionString);
        await connection.OpenAsync();
        var wire = edit.GetRawText();
        await using var prepare = new NpgsqlCommand("SELECT ${durable.namespace}.prepare_edit($1, '${durable.contract}')::text", connection);
        prepare.Parameters.AddWithValue(wire);
        var prepared = JsonSerializer.Deserialize<JsonElement>((string)(await prepare.ExecuteScalarAsync())!);
        if (prepared.TryGetProperty("bad", out _)) return Results.BadRequest();
        string json;
        if (prepared.TryGetProperty("receipt", out var receipt)) json = receipt.GetRawText();
        else
        {
            var candidate = prepared.GetProperty("candidate");
            int status = 200;
<#if operation.rule!false>
            try
            {
                foreach (var ruleId in new[] { <#list operation.ruleNames as id>"${id?j_string}"<#sep>, </#sep></#list> })
                {
                    var decision = ${operation.name}Rules.Check(ruleId, candidate);
                    if (decision != true)
                    {
                        status = decision is null ? 501 : 422;
                        break;
                    }
                }
            }
            catch (Exception)
            {
                status = 500;
            }
</#if>
            await using var commit = new NpgsqlCommand("SELECT ${durable.namespace}.submit_edit($1, '${durable.contract}', CAST($2 AS jsonb), $3)::text", connection);
            commit.Parameters.AddWithValue(wire);
            commit.Parameters.AddWithValue(candidate.GetRawText());
            commit.Parameters.AddWithValue(status);
            var value = await commit.ExecuteScalarAsync();
            if (value is DBNull && status != 200)
            {
                var detail = status == 501 ? "Rule not implemented" :
                    status == 422 ? "Rule rejected" : "Rule evaluation failed";
                return Results.Json(new { detail }, statusCode: status);
            }
            json = (string?)value ?? throw new InvalidOperationException();
        }
        var result = JsonSerializer.Deserialize<${operation.name}Response>(json, new JsonSerializerOptions
        {
            UnmappedMemberHandling = JsonUnmappedMemberHandling.Disallow
        }) ?? throw new InvalidOperationException();
        if (result.id != id.GetString() || result.status is not ("accepted" or "pending" or "conflict" or "invalid"))
            throw new InvalidOperationException();
        return Results.Ok(result);
    }
    catch (Exception)
    {
        return Results.Json(new { detail = "Persistence unavailable" }, statusCode: 500);
    }
});
