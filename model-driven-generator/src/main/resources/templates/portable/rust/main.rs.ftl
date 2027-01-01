<#function rustString text>
    <#return text?replace("\\", "\\\\")?replace('"', '\\"')?replace("\r", "\\r")?replace("\n", "\\n")?replace("\t", "\\t")>
</#function>
<#assign types = {"string":"String", "integer":"i32", "bool":"bool"}>
<#macro nestedRecords fields owner>
<#list fields as field>
<#if field.type == "children" || field.type == "object">
<#local path = owner + "_" + field.name>
<@nestedRecords fields=field.fields owner=path/>
#[derive(Deserialize, Serialize)]
#[serde(deny_unknown_fields)]
#[allow(non_snake_case, non_camel_case_types)]
pub struct ${path} {
<#list field.fields as part>
    #[serde(rename = "${rustString(part.name)}")]
    pub field_${part.name}: <#if part.type == "object">${path}_${part.name}<#elseif part.type == "children">Vec<${path}_${part.name}><#else>${types[part.type]}</#if>,
</#list>
}

impl ${path} {
    // Serde also accepts positional arrays for structs. Check object shape before conversion.
    fn named(value: &Value) -> bool {
        value.is_object()<#list field.fields as part><#if part.type == "object">
            && value.get("${part.name}").is_some_and(${path}_${part.name}::named)<#elseif part.type == "children">
            && value.get("${part.name}").and_then(Value::as_array)
                .is_some_and(|items| (1..=100).contains(&items.len()) && items.iter().all(${path}_${part.name}::named))</#if></#list>
    }

    fn valid(&self) -> bool {
        true<#list field.fields as part><#if part.type == "object">
            && self.field_${part.name}.valid()<#elseif part.type == "children">
            && {
                let mut ids = std::collections::HashSet::new();
                self.field_${part.name}.iter().all(|item| item.valid() && ids.insert(&item.field_id))
            }<#elseif part.type == "string">
            && !self.field_${part.name}.trim().is_empty() && !self.field_${part.name}.as_bytes().contains(&0)</#if></#list>
    }
}

</#if>
</#list>
</#macro>
use axum::{extract::rejection::JsonRejection, http::StatusCode, routing::post, Json, Router};
use serde::{Deserialize, Serialize};
use serde_json::{Map, Value};
<#if protectedApi>
mod modux_access;
</#if>

<#list ops as operation>
<@nestedRecords fields=operation.inputs owner=operation.name/>
#[derive(Deserialize<#if operation.durable??>, Serialize</#if>)]
#[serde(deny_unknown_fields)]
#[allow(non_snake_case)]
pub struct ${operation.name}Request {
<#list operation.inputs as field>
    #[serde(rename = "${rustString(field.name)}")]
    pub field_${field.name}: <#if field.type == "object">${operation.name}_${field.name}<#elseif field.type == "children">Vec<${operation.name}_${field.name}><#else>${types[field.type]}</#if>,
</#list>
}

#[derive(Serialize<#if operation.durable??>, Deserialize</#if>)]
<#if operation.durable??>
#[serde(deny_unknown_fields)]
</#if>
#[allow(non_snake_case)]
pub struct ${operation.name}Response {
<#list operation.outputs as field>
    #[serde(rename = "${rustString(field.name)}")]
    pub field_${field.name}: ${types[field.type]},
</#list>
}

<#if operation.rule!false>
#[path = "../${slug}-custom/rust/rules/${operation.name}.rs"]
#[allow(non_snake_case)]
mod rule_${operation.name};

</#if>
<#if operation.custom>
#[path = "../${slug}-custom/rust/${operation.name}.rs"]
#[allow(non_snake_case)]
mod hook_${operation.name};

</#if>
#[allow(non_snake_case)]
async fn post_${operation.name}(
<#if operation.access?has_content>
    axum::extract::State(access): axum::extract::State<std::sync::Arc<modux_access::Access>>,
    headers: axum::http::HeaderMap,
</#if>
    body: Result<Json<Map<String, Value>>, JsonRejection>,
) -> Result<<#if operation.custom || operation.durable?? || operation.access?has_content>axum::response::Response<#else>Json<${operation.name}Response></#if>, StatusCode> {
    let Json(fields) = body.map_err(|_| StatusCode::BAD_REQUEST)?;
<#list operation.inputs as field>
<#if field.type == "object">
    if !fields.get("${rustString(field.name)}").is_some_and(${operation.name}_${field.name}::named) {
        return Err(StatusCode::BAD_REQUEST);
    }
<#elseif field.type == "children">
    if !fields.get("${rustString(field.name)}").and_then(Value::as_array)
        .is_some_and(|items| (1..=100).contains(&items.len()) && items.iter().all(${operation.name}_${field.name}::named)) {
        return Err(StatusCode::BAD_REQUEST);
    }
</#if>
</#list>
    let request: ${operation.name}Request = serde_json::from_value(Value::Object(fields))
        .map_err(|_| StatusCode::BAD_REQUEST)?;
<#list operation.inputs as field>
<#if field.type == "string" && field.required>
    if request.field_${field.name}.trim().is_empty()<#if operation.durable??> || request.field_${field.name}.as_bytes().contains(&0)</#if> {
        return Err(StatusCode::BAD_REQUEST);
    }
<#elseif field.type == "object">
    if !request.field_${field.name}.valid() {
        return Err(StatusCode::BAD_REQUEST);
    }
<#elseif field.type == "children">
    let mut ids = std::collections::HashSet::new();
    if request.field_${field.name}.iter().any(|item| !item.valid() || !ids.insert(&item.field_id)) {
        return Err(StatusCode::BAD_REQUEST);
    }
</#if>
</#list>
<#if operation.access?has_content>
    if let Some(response) = access.rejection(&headers, "${operation.access.context}", "${operation.access.permission}",
        <#if operation.access.scopeField == "*">None<#else>Some(&request.field_${operation.access.scopeField})</#if>) {
        return Ok(response);
    }
</#if>
<#if operation.durable??>
    use axum::response::IntoResponse;
    use std::{env, time::Duration};

    async fn submit(request: ${operation.name}Request) -> Option<<#if operation.rule!false>axum::response::Response<#else>${operation.name}Response</#if>> {
<#if operation.rule!false>
        let candidate = serde_json::to_value(&request).ok()?;
        let mut rule_status: i32 = 200;
        for rule_id in [<#list operation.ruleNames as id>"${rustString(id)}"<#sep>, </#sep></#list>] {
            rule_status = match std::panic::catch_unwind(|| rule_${operation.name}::check(rule_id, &candidate)) {
                Ok(Some(true)) => continue,
                Ok(Some(false)) => 422,
                Ok(None) => 501,
                Err(_) => 500,
            };
            break;
        }
</#if>
        fn setting(name: &str) -> Option<String> {
            env::var(name).ok().filter(|value| !value.trim().is_empty())
        }
        let host = setting("PGHOST")?;
        let port = setting("PGPORT")?.parse::<u16>().ok()?;
        if host != "127.0.0.1" || port == 0 { return None; }
        let (client, connection) = tokio_postgres::Config::new()
            .host(&host).port(port)
            .dbname(&setting("PGDATABASE")?)
            .user(&setting("PGUSER")?)
            .password(setting("PGPASSWORD")?)
            .connect_timeout(Duration::from_secs(5))
            .options("-c statement_timeout=10000")
            .connect(tokio_postgres::NoTls).await.ok()?;
        tokio::spawn(async move { let _ = connection.await; });
        let payload = serde_json::to_string(&request).ok()?;
        let row = client.query_one(
            "SELECT ${durable.namespace}.submit<#if operation.rule!false>_checked</#if>(CAST($1::text AS jsonb), '${durable.contract}'<#if operation.rule!false>, $2</#if>)::text",
            &[&payload<#if operation.rule!false>, &rule_status</#if>]).await.ok()?;
<#if operation.rule!false>
        let Some(json) = row.try_get::<_, Option<&str>>(0).ok()? else {
            let detail = match rule_status {
                501 => "Rule not implemented",
                422 => "Rule rejected",
                500 => "Rule evaluation failed",
                _ => return None,
            };
            return Some((StatusCode::from_u16(rule_status as u16).ok()?,
                Json(serde_json::json!({"detail": detail}))).into_response());
        };
        let receipt: ${operation.name}Response = serde_json::from_str(json).ok()?;
<#else>
        let receipt: ${operation.name}Response = serde_json::from_str(row.try_get(0).ok()?).ok()?;
</#if>
        if receipt.field_id != request.field_id ||
            !matches!(receipt.field_status.as_str(), "accepted" | "pending" | "conflict" | "invalid") {
            return None;
        }
        Some(<#if operation.rule!false>Json(receipt).into_response()<#else>receipt</#if>)
    }

    match tokio::time::timeout(Duration::from_secs(15), submit(request)).await {
        Ok(Some(receipt)) => Ok(<#if operation.rule!false>receipt<#else>Json(receipt).into_response()</#if>),
        _ => Ok((StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!({"detail": "Persistence unavailable"}))).into_response()),
    }
<#elseif operation.custom>
    use axum::response::IntoResponse;
    // The response struct guarantees an exact shape and non-null scalar types.
    match std::panic::catch_unwind(|| hook_${operation.name}::handle(request)) {
        Ok(Some(response)) => Ok(Json(response).into_response()),
        Ok(None) => Err(StatusCode::NOT_IMPLEMENTED),
        Err(_) => Ok((StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!({"detail": "Invalid custom response"}))).into_response()),
    }
<#else>
<#if operation.access?has_content>
    use axum::response::IntoResponse;
</#if>
    Ok(Json(${operation.name}Response {
<#list operation.bindings as binding>
<#if binding.template>
        field_${binding.target}: format!("{}{}{}", "${rustString(binding.prefix)}", request.field_${binding.source}, "${rustString(binding.suffix)}"),
<#else>
        field_${binding.target}: request.field_${binding.source}.clone(),
</#if>
</#list>
    })<#if operation.access?has_content>.into_response()</#if>)
</#if>
}

<#if (durable.childEdits)!false>
<#include "edit.rs.ftl">
</#if>
</#list>
#[tokio::main]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    let app = Router::new()
<#list ops as operation>
        .route("${rustString(operation.route)}", post(post_${operation.name})<#if (durable.childEdits)!false>.patch(patch_${operation.name})</#if>)
</#list>
<#if protectedApi>
        .with_state(std::sync::Arc::new(modux_access::Access::load()))
</#if>
        .layer(axum::middleware::map_response(|mut response: axum::response::Response| async move {
            response.headers_mut().insert(axum::http::header::CACHE_CONTROL,
                axum::http::HeaderValue::from_static("no-store"));
            response
        }));
    let port: u16 = std::env::var("PORT").unwrap_or_else(|_| "${port}".to_owned()).parse()?;
    let listener = tokio::net::TcpListener::bind((std::net::Ipv4Addr::LOCALHOST, port)).await?;
    axum::serve(listener, app).await?;
    Ok(())
}
