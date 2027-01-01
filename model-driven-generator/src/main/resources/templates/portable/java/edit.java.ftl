
<#if quarkus>
    @jakarta.ws.rs.PATCH
    @Path("${jstr(operation.route)}")
    public Response patch${operation.name}(byte[] body<#if operation.access?has_content>, @jakarta.ws.rs.HeaderParam("Authorization") String authorization</#if>) {
<#else>
    @io.micronaut.scheduling.annotation.ExecuteOn(io.micronaut.scheduling.TaskExecutors.BLOCKING)
    @io.micronaut.http.annotation.Patch("${jstr(operation.route)}")
    public HttpResponse<?> patch${operation.name}(@Body byte[] body<#if operation.access?has_content>, @io.micronaut.core.annotation.Nullable @io.micronaut.http.annotation.Header("Authorization") String authorization</#if>) {
</#if>
        var edit = parse(body);
        if (edit == null || !edit.path("id").isTextual()<#if operation.access?has_content> || !edit.path("tenant").isTextual()</#if>) {
            return <#if quarkus>Response.status(400).header("Cache-Control", "no-store").build()<#else>HttpResponse.badRequest().header("Cache-Control", "no-store")</#if>;
        }
<#if operation.access?has_content>
        int status = ACCESS.check(authorization, "${operation.access.context}", "${operation.access.permission}", edit.get("tenant").textValue());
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
        try (var connection = database()) {
            var wire = edit.toString();
            JsonNode prepared;
            try (var statement = connection.prepareStatement("SELECT ${durable.namespace}.prepare_edit(?, '${durable.contract}')::text")) {
                statement.setString(1, wire);
                statement.setQueryTimeout(10);
                try (var rows = statement.executeQuery()) {
                    if (!rows.next()) throw new IllegalStateException();
                    prepared = JSON.readTree(rows.getString(1));
                }
            }
            if (prepared.has("bad")) {
                return <#if quarkus>Response.status(400).header("Cache-Control", "no-store").build()<#else>HttpResponse.badRequest().header("Cache-Control", "no-store")</#if>;
            }
            var receipt = prepared.get("receipt");
            if (receipt == null) {
                var candidate = prepared.get("candidate");
                int decision = 200;
<#if operation.rule!false>
                try {
                    for (String id : new String[]{<#list operation.ruleNames as id>"${jstr(id)}"<#sep>, </#sep></#list>}) {
                        Boolean allowed = app.rules.${operation.name}Rules.check(id, candidate.deepCopy());
                        if (!Boolean.TRUE.equals(allowed)) {
                            decision = allowed == null ? 501 : 422;
                            break;
                        }
                    }
                } catch (RuntimeException | AssertionError | StackOverflowError failure) {
                    decision = 500;
                }
</#if>
                try (var statement = connection.prepareStatement("SELECT ${durable.namespace}.submit_edit(?, '${durable.contract}', CAST(? AS jsonb), ?)::text")) {
                    statement.setString(1, wire);
                    statement.setString(2, candidate.toString());
                    statement.setInt(3, decision);
                    statement.setQueryTimeout(10);
                    try (var rows = statement.executeQuery()) {
                        if (!rows.next()) throw new IllegalStateException();
                        if (rows.getString(1) == null && decision != 200) {
                            var error = java.util.Map.of("detail", decision == 501 ? "Rule not implemented" :
                                    decision == 422 ? "Rule rejected" : "Rule evaluation failed");
                            return <#if quarkus>Response.status(decision).entity(error).header("Cache-Control", "no-store").build()<#else>HttpResponse.status(HttpStatus.valueOf(decision)).header("Cache-Control", "no-store").body(error)</#if>;
                        }
                        receipt = JSON.readTree(rows.getString(1));
                    }
                }
            }
            if (!receipt.isObject() || receipt.size() != 3 || !edit.get("id").equals(receipt.get("id"))
                    || !receipt.path("version").isInt()
                    || !Set.of("accepted", "pending", "conflict", "invalid").contains(receipt.path("status").textValue())) {
                throw new IllegalStateException();
            }
            var response = new ${operation.name}Response(<#list operation.outputs as field>receipt.get("${jstr(field.name)}").${getters[field.type]}()<#sep>, </#sep></#list>);
            return <#if quarkus>Response.ok(response).header("Cache-Control", "no-store").build()<#else>HttpResponse.ok(response).header("Cache-Control", "no-store")</#if>;
        } catch (Exception failure) {
            var error = java.util.Map.of("detail", "Persistence unavailable");
            return <#if quarkus>Response.status(500).entity(error).header("Cache-Control", "no-store").build()<#else>HttpResponse.serverError(error).header("Cache-Control", "no-store")</#if>;
        }
    }
