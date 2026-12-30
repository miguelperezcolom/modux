[package]
name = "modux-${slug}"
version = "0.1.0"
edition = "2021"
publish = false

[dependencies]
axum = "0.8"
serde = { version = "1", features = ["derive"] }
tokio = { version = "1", features = ["macros", "rt-multi-thread", "net"<#if durable??>, "time"</#if>] }
serde_json = "1"
<#if durable??>
tokio-postgres = "0.7.19"
</#if>
