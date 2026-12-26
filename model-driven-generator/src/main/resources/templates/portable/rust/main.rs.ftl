<#function rustString text>
    <#return text?replace("\\", "\\\\")?replace('"', '\\"')?replace("\r", "\\r")?replace("\n", "\\n")?replace("\t", "\\t")>
</#function>
<#assign types = {"string":"String", "integer":"i32", "bool":"bool"}>
use axum::{extract::rejection::JsonRejection, http::StatusCode, routing::post, Json, Router};
use serde::{Deserialize, Serialize};
use serde_json::{Map, Value};

<#list ops as operation>
#[derive(Deserialize)]
#[serde(deny_unknown_fields)]
#[allow(non_snake_case)]
pub struct ${operation.name}Request {
<#list operation.inputs as field>
    #[serde(rename = "${rustString(field.name)}")]
    pub field_${field.name}: ${types[field.type]},
</#list>
}

#[derive(Serialize)]
#[allow(non_snake_case)]
pub struct ${operation.name}Response {
<#list operation.outputs as field>
    #[serde(rename = "${rustString(field.name)}")]
    pub field_${field.name}: ${types[field.type]},
</#list>
}

<#if operation.custom>
#[path = "../${slug}-custom/rust/${operation.name}.rs"]
#[allow(non_snake_case)]
mod hook_${operation.name};

</#if>
#[allow(non_snake_case)]
async fn post_${operation.name}(
    body: Result<Json<Map<String, Value>>, JsonRejection>,
) -> Result<Json<${operation.name}Response>, StatusCode> {
    let Json(fields) = body.map_err(|_| StatusCode::BAD_REQUEST)?;
    let request: ${operation.name}Request = serde_json::from_value(Value::Object(fields))
        .map_err(|_| StatusCode::BAD_REQUEST)?;
<#list operation.inputs as field>
<#if field.type == "string" && field.required>
    if request.field_${field.name}.trim().is_empty() {
        return Err(StatusCode::BAD_REQUEST);
    }
</#if>
</#list>
<#if operation.custom>
    hook_${operation.name}::handle(request).map(Json).ok_or(StatusCode::NOT_IMPLEMENTED)
<#else>
    Ok(Json(${operation.name}Response {
<#list operation.bindings as binding>
<#if binding.template>
        field_${binding.target}: format!("{}{}{}", "${rustString(binding.prefix)}", request.field_${binding.source}, "${rustString(binding.suffix)}"),
<#else>
        field_${binding.target}: request.field_${binding.source}.clone(),
</#if>
</#list>
    }))
</#if>
}

</#list>
#[tokio::main]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    let app = Router::new()
<#list ops as operation>
        .route("${rustString(operation.route)}", post(post_${operation.name}))<#if operation?is_last>;</#if>
</#list>
    let port: u16 = std::env::var("PORT").unwrap_or_else(|_| "${port}".to_owned()).parse()?;
    let listener = tokio::net::TcpListener::bind((std::net::Ipv4Addr::LOCALHOST, port)).await?;
    axum::serve(listener, app).await?;
    Ok(())
}
