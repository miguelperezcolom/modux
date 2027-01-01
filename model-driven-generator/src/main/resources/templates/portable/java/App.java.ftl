<#assign quarkus = profile == "java-quarkus">
<#assign types = {"string":"String", "integer":"int", "bool":"boolean"}>
<#assign getters = {"string":"textValue", "integer":"intValue", "bool":"booleanValue"}>
<#macro recordFields fields owner=""><#list fields as field><#if field.type == "children">java.util.List<${owner}_${field.name}><#elseif field.type == "object">${owner}_${field.name}<#else>${types[field.type]}</#if> ${field.name}<#sep>, </#sep></#list></#macro>
<#macro rejectInvalid fields operation owner>
<#list fields as field>
<#local value = 'json.path("' + jstr(field.name) + '")'>
<#if field.type == "string">
                || !${value}.isTextual() || !NON_BLANK.matcher(${value}.textValue()).find()<#if operation.durable??> || ${value}.textValue().indexOf(0) >= 0</#if>
<#elseif field.type == "children" || field.type == "object">
                || !valid${owner}_${field.name}(${value})
<#elseif field.type == "integer">
                || !${value}.isIntegralNumber() || !${value}.canConvertToInt()
<#else>
                || !${value}.isBoolean()
</#if>
</#list>
</#macro>
<#macro nestedRecords fields owner operation>
<#list fields as field>
<#if field.type == "children" || field.type == "object">
<#local path = owner + "_" + field.name>
<@nestedRecords fields=field.fields owner=path operation=operation/>
    public record ${path}(<@recordFields fields=field.fields owner=path/>) {
        @Override public String toString() { return getClass().getSimpleName() + "[redacted]"; }
    }

<#if field.type == "children">
    private static boolean valid${path}(JsonNode items) {
        if (!items.isArray() || items.size() < 1 || items.size() > 100) return false;
        var ids = new java.util.HashSet<String>();
        for (var item : items) {
            if (!valid${path}__item(item) || !ids.add(item.get("id").textValue())) return false;
        }
        return true;
    }

</#if>
    private static boolean valid${path}<#if field.type == "children">__item</#if>(JsonNode json) {
        return !(!json.isObject() || json.size() != ${field.fields?size?c}
<@rejectInvalid fields=field.fields operation=operation owner=path/>
        );
    }

</#if>
</#list>
</#macro>
package app;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.io.IOException;
<#if durable??>
import org.postgresql.ds.PGSimpleDataSource;
import java.util.Set;
</#if>
<#if quarkus>
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

<#if protectedApi>
@io.quarkus.runtime.Startup
</#if>
@Path("/")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
<#else>
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Post;
import io.micronaut.runtime.Micronaut;

@Controller
</#if>
public class App {
<#if protectedApi>
    private static final ModuxAccess ACCESS = new ModuxAccess();
</#if>
    // String.isBlank() omits non-breaking spaces and NEXT LINE. Match Unicode White_Space.
    private static final java.util.regex.Pattern NON_BLANK = java.util.regex.Pattern.compile("\\P{IsWhite_Space}");

    private static final ObjectReader JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .build().reader();
<#if !quarkus>

    public static void main(String[] args) {
        Micronaut.run(App.class, args);
    }
</#if>

<#if durable??>
    private static String setting(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalStateException();
        return value;
    }

    private static java.sql.Connection database() throws Exception {
        if (!"127.0.0.1".equals(setting("PGHOST"))) throw new IllegalStateException();
        var source = new PGSimpleDataSource();
        source.setServerNames(new String[]{"127.0.0.1"});
        int port = Integer.parseInt(setting("PGPORT"));
        if (port < 1 || port > 65535) throw new IllegalStateException();
        source.setPortNumbers(new int[]{port});
        source.setDatabaseName(setting("PGDATABASE"));
        source.setUser(setting("PGUSER"));
        source.setPassword(setting("PGPASSWORD"));
        source.setConnectTimeout(5);
        source.setSocketTimeout(15);
        return source.getConnection();
    }

    private static JsonNode submit(JsonNode command<#if ops[0].rule!false>, int ruleStatus</#if>) throws Exception {
        try (var connection = database();
             var statement = connection.prepareStatement("SELECT ${durable.namespace}.submit<#if ops[0].rule!false>_checked</#if>(CAST(? AS jsonb), '${durable.contract}'<#if ops[0].rule!false>, ?</#if>)::text")) {
            statement.setString(1, command.toString());
<#if ops[0].rule!false>
            statement.setInt(2, ruleStatus);
</#if>
            statement.setQueryTimeout(10);
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) throw new IllegalStateException();
<#if ops[0].rule!false>
                if (rows.getString(1) == null && ruleStatus != 200) return null;
</#if>
                var result = JSON.readTree(rows.getString(1));
                if (!result.isObject() || result.size() != 3 || !command.get("id").equals(result.get("id"))
                        || !result.path("version").isInt()
                        || !Set.of("accepted", "pending", "conflict", "invalid").contains(result.path("status").textValue()))
                    throw new IllegalStateException();
                return result;
            }
        }
    }

</#if>
    private static <#if quarkus>Response<#else>HttpResponse<?></#if> invalidCustomResponse() {
        var error = java.util.Map.of("detail", "Invalid custom response");
        return <#if quarkus>Response.status(500).entity(error).header("Cache-Control", "no-store").build()<#else>HttpResponse.serverError(error).header("Cache-Control", "no-store")</#if>;
    }

    // Check wire types before binding. In particular, "1" and 1 are different inputs.
    private static JsonNode parse(byte[] body) {
        if (body == null) return null;
        try {
            return JSON.readTree(body);
        } catch (IOException invalidJson) {
            return null;
        }
    }
<#list ops as operation>

<@nestedRecords fields=operation.inputs owner=operation.name operation=operation/>
    public record ${operation.name}Request(<@recordFields fields=operation.inputs owner=operation.name/>) {
        @Override public String toString() { return getClass().getSimpleName() + "[redacted]"; }
    }
    // A required string may be empty. Micronaut's default excludes empty values.
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record ${operation.name}Response(<@recordFields fields=operation.outputs/>) {
        @Override public String toString() { return getClass().getSimpleName() + "[redacted]"; }
    }

<#if quarkus>
    @POST
    @Path("${jstr(operation.route)}")
    public Response post${operation.name}(byte[] body<#if operation.access?has_content>, @jakarta.ws.rs.HeaderParam("Authorization") String authorization</#if>) {
<#else>
<#if operation.durable??>
    @io.micronaut.scheduling.annotation.ExecuteOn(io.micronaut.scheduling.TaskExecutors.BLOCKING)
</#if>
    @Post("${jstr(operation.route)}")
    public HttpResponse<?> post${operation.name}(@Body byte[] body<#if operation.access?has_content>, @io.micronaut.core.annotation.Nullable @io.micronaut.http.annotation.Header("Authorization") String authorization</#if>) {
</#if>
        var json = parse(body);
        if (json == null || !json.isObject() || json.size() != ${operation.inputs?size?c}
<@rejectInvalid fields=operation.inputs operation=operation owner=operation.name/>
        ) {
            return <#if quarkus>Response.status(400).header("Cache-Control", "no-store").build()<#else>HttpResponse.badRequest().header("Cache-Control", "no-store")</#if>;
        }
<#if operation.access?has_content>
        int status = ACCESS.check(authorization, "${operation.access.context}", "${operation.access.permission}",
                <#if operation.access.scopeField == "*">null<#else>json.get("${operation.access.scopeField}").textValue()</#if>);
        if (status != 200) {
            var error = java.util.Map.of("detail", status == 401 ? "Authentication required" : "Permission denied");
<#if quarkus>
            var rejected = Response.status(status).header("Cache-Control", "no-store");
            if (status == 401) rejected.header("WWW-Authenticate", "Bearer");
            return rejected.entity(error).build();
<#else>
            var rejected = HttpResponse.status(HttpStatus.valueOf(status)).header("Cache-Control", "no-store");
            if (status == 401) rejected.header("WWW-Authenticate", "Bearer");
            return rejected.body(error);
</#if>
        }
</#if>
<#if operation.durable??>
        ${operation.name}Response response;
        try {
<#if operation.rule!false>
            int ruleStatus = 200;
            try {
                for (String ruleId : new String[]{<#list operation.ruleNames as id>"${jstr(id)}"<#sep>, </#sep></#list>}) {
                    Boolean decision = app.rules.${operation.name}Rules.check(ruleId, json.deepCopy());
                    if (!Boolean.TRUE.equals(decision)) {
                        ruleStatus = decision == null ? 501 : 422;
                        break;
                    }
                }
            } catch (RuntimeException | AssertionError | StackOverflowError failure) {
                ruleStatus = 500;
            }
            var receipt = submit(json, ruleStatus);
            if (receipt == null) {
                var error = java.util.Map.of("detail", ruleStatus == 501 ? "Rule not implemented" :
                        ruleStatus == 422 ? "Rule rejected" : "Rule evaluation failed");
                return <#if quarkus>Response.status(ruleStatus).entity(error).header("Cache-Control", "no-store").build()<#else>HttpResponse.status(HttpStatus.valueOf(ruleStatus)).header("Cache-Control", "no-store").body(error)</#if>;
            }
<#else>
            var receipt = submit(json);
</#if>
            response = new ${operation.name}Response(<#list operation.outputs as field>receipt.get("${jstr(field.name)}").${getters[field.type]}()<#sep>, </#sep></#list>);
        } catch (Exception failure) {
            var error = java.util.Map.of("detail", "Persistence unavailable");
            return <#if quarkus>Response.status(500).entity(error).header("Cache-Control", "no-store").build()<#else>HttpResponse.serverError(error).header("Cache-Control", "no-store")</#if>;
        }
<#else>
        var request = new ${operation.name}Request(<#list operation.inputs as field>json.get("${jstr(field.name)}").${getters[field.type]}()<#sep>, </#sep></#list>);
<#if operation.custom>
        ${operation.name}Response response;
        try {
            response = ${operation.name}Hook.handle(request);
        } catch (RuntimeException failure) {
            return invalidCustomResponse();
        }
        if (response == null) return <#if quarkus>Response.status(501).header("Cache-Control", "no-store").build()<#else>HttpResponse.status(HttpStatus.NOT_IMPLEMENTED).header("Cache-Control", "no-store")</#if>;
<#list operation.outputs as field>
<#if field.type == "string">
        if (response.${field.name}() == null) return invalidCustomResponse();
</#if>
</#list>
<#else>
        var response = new ${operation.name}Response(<#list operation.outputs as field><#list operation.bindings as binding><#if binding.target == field.name><#if binding.template>"${jstr(binding.prefix)}" + request.${binding.source}() + "${jstr(binding.suffix)}"<#else>request.${binding.source}()</#if></#if></#list><#sep>, </#sep></#list>);
</#if>
</#if>
        return <#if quarkus>Response.ok(response).header("Cache-Control", "no-store").build()<#else>HttpResponse.ok(response).header("Cache-Control", "no-store")</#if>;
    }
<#if (durable.childEdits)!false>
<#include "edit.java.ftl">
</#if>
</#list>
}
