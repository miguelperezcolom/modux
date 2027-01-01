#[allow(non_snake_case)]
async fn patch_${operation.name}(
<#if operation.access?has_content>
    axum::extract::State(access): axum::extract::State<std::sync::Arc<modux_access::Access>>,
    headers: axum::http::HeaderMap,
</#if>
    body: Result<Json<Map<String, Value>>, JsonRejection>,
) -> Result<axum::response::Response, StatusCode> {
    use axum::response::IntoResponse;
    use std::{env, time::Duration};
    let Json(fields) = body.map_err(|_| StatusCode::BAD_REQUEST)?;
    let id = fields.get("id").and_then(Value::as_str).ok_or(StatusCode::BAD_REQUEST)?;
<#if operation.access?has_content>
    let tenant = fields.get("tenant").and_then(Value::as_str).ok_or(StatusCode::BAD_REQUEST)?;
    if let Some(response) = access.rejection(&headers, "${operation.access.context}", "${operation.access.permission}", Some(tenant)) {
        return Ok(response);
    }
</#if>
    async fn apply_edit(fields: &Map<String, Value>, id: &str) -> Option<axum::response::Response> {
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
        let wire = serde_json::to_string(fields).ok()?;
        let row = client.query_one(
            "SELECT ${durable.namespace}.prepare_edit($1, '${durable.contract}')::text",
            &[&wire]).await.ok()?;
        let mut prepared: Value = serde_json::from_str(row.try_get(0).ok()?).ok()?;
        if prepared.get("bad").is_some() { return Some(StatusCode::BAD_REQUEST.into_response()); }
        let receipt: ${operation.name}Response = if let Some(value) = prepared.get_mut("receipt") {
            serde_json::from_value(value.take()).ok()?
        } else {
            let candidate = prepared.get("candidate")?;
<#if operation.rule!false>
            let mut status: i32 = 200;
            for rule_id in [<#list operation.ruleNames as id>"${rustString(id)}"<#sep>, </#sep></#list>] {
                status = match std::panic::catch_unwind(|| rule_${operation.name}::check(rule_id, candidate)) {
                    Ok(Some(true)) => continue,
                    Ok(Some(false)) => 422,
                    Ok(None) => 501,
                    Err(_) => 500,
                };
                break;
            }
<#else>
            let status: i32 = 200;
</#if>
            let serialized = serde_json::to_string(candidate).ok()?;
            let result = client.query_one(
                "SELECT ${durable.namespace}.submit_edit($1, '${durable.contract}', CAST($2::text AS jsonb), $3)::text",
                &[&wire, &serialized, &status]).await.ok()?;
            let Some(json) = result.try_get::<_, Option<&str>>(0).ok()? else {
                let detail = match status {
                    501 => "Rule not implemented",
                    422 => "Rule rejected",
                    500 => "Rule evaluation failed",
                    _ => return None,
                };
                return Some((StatusCode::from_u16(status as u16).ok()?,
                    Json(serde_json::json!({"detail": detail}))).into_response());
            };
            serde_json::from_str(json).ok()?
        };
        if receipt.field_id != id || !matches!(receipt.field_status.as_str(), "accepted" | "pending" | "conflict" | "invalid") {
            return None;
        }
        Some(Json(receipt).into_response())
    }
    match tokio::time::timeout(Duration::from_secs(15), apply_edit(&fields, id)).await {
        Ok(Some(receipt)) => Ok(receipt),
        _ => Ok((StatusCode::INTERNAL_SERVER_ERROR,
            Json(serde_json::json!({"detail": "Persistence unavailable"}))).into_response()),
    }
}
