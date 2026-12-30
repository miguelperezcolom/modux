using Microsoft.IdentityModel.JsonWebTokens;
using Microsoft.IdentityModel.Tokens;
using System.Security.Cryptography;
using System.Text.Json;
using System.Text.RegularExpressions;

// Read configuration once, before binding the listener. Never perform remote key discovery.
sealed class ModuxAccess
{
    readonly Dictionary<(string, string), int> positions = new();
    readonly JsonWebTokenHandler handler = new();
    readonly TokenValidationParameters validation;

    static string Setting(string name) =>
        Environment.GetEnvironmentVariable(name) is string s && !string.IsNullOrWhiteSpace(s)
            ? s : throw new InvalidOperationException("Missing " + name);

    public ModuxAccess()
    {
        using var key = RSA.Create();
        var pem = File.ReadAllText(Setting("MODUX_PUBLIC_KEY"));
        if (!pem.TrimStart().StartsWith("-----BEGIN PUBLIC KEY-----", StringComparison.Ordinal))
            throw new InvalidOperationException("Expected public key");
        key.ImportFromPem(pem);
        if (key.KeySize < 2048) throw new InvalidOperationException("Expected at least 2048 bits");
        validation = new TokenValidationParameters
        {
            RequireSignedTokens = true,
            ValidateIssuerSigningKey = true,
            IssuerSigningKey = new RsaSecurityKey(key.ExportParameters(false)),
            ValidAlgorithms = new[] { SecurityAlgorithms.RsaSha256 },
            ValidateIssuer = true,
            ValidIssuer = Setting("MODUX_ISSUER"),
            ValidateAudience = true,
            ValidAudience = Setting("MODUX_AUDIENCE"),
            IgnoreTrailingSlashWhenValidatingAudience = false,
            RequireExpirationTime = true,
            ValidateLifetime = true,
            ClockSkew = TimeSpan.Zero
        };
        using var catalog = JsonDocument.Parse(File.ReadAllText(Setting("MODUX_PERMISSIONS")));
<#list ops as op>
<#if op.access?has_content>
        Register(catalog.RootElement, "${op.access.context}", "${op.access.permission}");
</#if>
</#list>
    }

    void Register(JsonElement catalog, string context, string permission)
    {
        var bits = catalog.GetProperty(context).GetProperty("bits").EnumerateArray();
        positions[(context, permission)] = bits.Select((entry, i) => (entry, i))
            .Single(pair => pair.entry.GetString() == permission).i;
    }

    static bool Contains(JsonElement grants, string name, int bit)
    {
        if (!grants.TryGetProperty(name, out var value) || value.ValueKind != JsonValueKind.String)
            return false;
        var text = value.GetString()!;
        if (text.Length > 8192 || !Regex.IsMatch(text, @"\A[A-Za-z0-9_-]+\z")) return false;
        try
        {
            var bytes = Base64UrlEncoder.DecodeBytes(text);
            return Base64UrlEncoder.Encode(bytes) == text && bit / 8 < bytes.Length &&
                (bytes[bit / 8] & (1 << (bit % 8))) != 0;
        }
        catch (FormatException) { return false; }
    }

    async Task<int> Check(HttpContext http, string context, string permission, string? scope)
    {
        var header = http.Request.Headers.Authorization.ToString();
        if (!header.StartsWith("Bearer ", StringComparison.OrdinalIgnoreCase)) return 401;
        JsonElement claims;
        try
        {
            var result = await handler.ValidateTokenAsync(header[7..], validation);
            if (!result.IsValid || result.SecurityToken is not JsonWebToken jwt || jwt.IsEncrypted) return 401;
            using var json = JsonDocument.Parse(Base64UrlEncoder.DecodeBytes(jwt.EncodedPayload));
            claims = json.RootElement.Clone();
            var now = DateTimeOffset.UtcNow.ToUnixTimeSeconds();
            if (string.IsNullOrWhiteSpace(claims.GetProperty("sub").GetString()) ||
                claims.GetProperty("exp").GetInt64() <= now ||
                (claims.TryGetProperty("iat", out var issued) && issued.GetInt64() > now) ||
                (claims.TryGetProperty("nbf", out var start) && start.GetInt64() > now)) return 401;
        }
        catch (Exception) { return 401; }

        if (scope != null && !Regex.IsMatch(scope, @"\A[a-z][a-z0-9_-]*:[a-z0-9_-]+\z")) return 403;
<#if (ops[0].durable.tenancy)??>
        var tenant = Setting("PGDATABASE");
        if (!claims.TryGetProperty("tenantId", out var id) || id.ValueKind != JsonValueKind.String ||
            id.GetString() != tenant || scope != "tenant:" + tenant) return 403;
</#if>
        if (!claims.TryGetProperty("perm", out var areas) || areas.ValueKind != JsonValueKind.Object ||
            !areas.TryGetProperty(context, out var grants) || grants.ValueKind != JsonValueKind.Object ||
            !grants.TryGetProperty("v", out var version) || version.ValueKind != JsonValueKind.Number ||
            !version.TryGetInt64(out var number) || number < 1) return 403;

        int bit = positions[(context, permission)];
        return Contains(grants, "*", bit) || (scope != null && Contains(grants, scope, bit)) ? 200 : 403;
    }

    public async Task<IResult?> Rejection(HttpContext http, string context, string permission, string? scope)
    {
        var status = await Check(http, context, permission, scope);
        if (status == 200) return null;
        if (status == 401) http.Response.Headers.WWWAuthenticate = "Bearer";
        return Results.Json(new { detail = status == 401 ? "Authentication required" : "Permission denied" },
            statusCode: status);
    }
}
