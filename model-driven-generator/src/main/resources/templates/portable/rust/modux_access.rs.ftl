use axum::{http::{HeaderMap, StatusCode}, response::{IntoResponse, Response}, Json};
use base64::{engine::general_purpose::URL_SAFE_NO_PAD, Engine};
use jsonwebtoken::{decode, Algorithm, DecodingKey, Validation};
use regex::Regex;
use rsa::{pkcs1::EncodeRsaPublicKey, pkcs8::DecodePublicKey, traits::PublicKeyParts, RsaPublicKey};
use serde_json::{json, Value};
use std::{collections::HashMap, env, fs, time::{SystemTime, UNIX_EPOCH}};

pub struct Access {
    key: DecodingKey,
    validation: Validation,
    positions: HashMap<(&'static str, &'static str), usize>,
    scope: Regex,
}

fn setting(name: &str) -> String {
    env::var(name).ok().filter(|s| !s.trim().is_empty()).expect("Missing gateway setting")
}

fn contains(value: &Value, bit: usize) -> bool {
    let Some(text) = value.as_str().filter(|s| !s.is_empty() && s.len() <= 8192) else {
        return false;
    };
    URL_SAFE_NO_PAD.decode(text).ok()
        .and_then(|bytes| bytes.get(bit / 8).copied())
        .is_some_and(|byte| byte & (1 << (bit % 8)) != 0)
}

impl Access {
    pub fn load() -> Self {
        let pem = fs::read_to_string(setting("MODUX_PUBLIC_KEY")).expect("Missing public key");
        let rsa = RsaPublicKey::from_public_key_pem(&pem).expect("Expected RSA public key");
        assert!(rsa.n().bits() >= 2048, "Expected at least 2048 bits");
        let key = DecodingKey::from_rsa_der(rsa.to_pkcs1_der().expect("Invalid RSA key").as_bytes());
        let mut validation = Validation::new(Algorithm::RS256);
        validation.leeway = 0;
        validation.validate_nbf = true;
        validation.set_required_spec_claims(&["iss", "aud", "exp", "sub"]);
        validation.set_audience(&[setting("MODUX_AUDIENCE")]);
        validation.set_issuer(&[setting("MODUX_ISSUER")]);

        let catalog: Value = serde_json::from_slice(
            &fs::read(setting("MODUX_PERMISSIONS")).expect("Missing catalog")
        ).expect("Invalid catalog");
        let mut positions = HashMap::new();
        for (context, permission) in [
<#list ops as op>
<#if op.access?has_content>
            ("${op.access.context}", "${op.access.permission}"),
</#if>
</#list>
        ] {
            let bits = catalog[context]["bits"].as_array().expect("Missing bits");
            let mut matching = bits.iter().enumerate().filter(|(_, b)| b.as_str() == Some(permission));
            positions.insert((context, permission), matching.next().expect("Missing permission").0);
            assert!(matching.next().is_none(), "Ambiguous permission");
        }
        Self { key, validation, positions, scope: Regex::new(r"\A[a-z][a-z0-9_-]*:[a-z0-9_-]+\z").unwrap() }
    }

    fn authenticate(&self, headers: &HeaderMap) -> Option<Value> {
        let (scheme, token) = headers.get("authorization")?.to_str().ok()?.split_once(' ')?;
        if !scheme.eq_ignore_ascii_case("Bearer") { return None; }
        let claims = decode::<Value>(token, &self.key, &self.validation).ok()?.claims;
        let now = SystemTime::now().duration_since(UNIX_EPOCH).ok()?.as_secs();
        if claims["sub"].as_str()?.trim().is_empty() || claims["exp"].as_u64()? <= now {
            return None;
        }
        for name in ["iat", "nbf"] {
            if let Some(value) = claims.get(name) {
                if value.as_u64()? > now { return None; }
            }
        }
        Some(claims)
    }

    pub fn rejection(&self, headers: &HeaderMap, context: &'static str, permission: &'static str,
                     scope: Option<&str>) -> Option<Response> {
        let Some(claims) = self.authenticate(headers) else {
            return Some((StatusCode::UNAUTHORIZED, [("WWW-Authenticate", "Bearer")],
                Json(json!({"detail": "Authentication required"}))).into_response());
        };
<#if (ops[0].durable.tenancy)??>
        let tenant = setting("PGDATABASE");
        if claims["tenantId"].as_str() != Some(tenant.as_str()) || scope != Some(format!("tenant:{tenant}").as_str()) {
            return Some((StatusCode::FORBIDDEN, Json(json!({"detail": "Permission denied"}))).into_response());
        }
</#if>
        let grants = &claims["perm"][context];
        let bit = self.positions[&(context, permission)];
        if grants["v"].as_u64().unwrap_or(0) > 0 && scope.is_none_or(|s| self.scope.is_match(s))
            && (contains(&grants["*"], bit) || scope.is_some_and(|s| contains(&grants[s], bit))) {
            return None;
        }
        Some((StatusCode::FORBIDDEN, Json(json!({"detail": "Permission denied"}))).into_response())
    }
}
