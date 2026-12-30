"""Local authorization for the Modux Access gateway contract."""
import base64
import json
import os
import re
from pathlib import Path

import jwt
from cryptography.hazmat.primitives.serialization import load_pem_public_key
from cryptography.hazmat.primitives.asymmetric.rsa import RSAPublicKey
from fastapi import HTTPException, Request


def setting(name):
    value = os.environ[name]
    if not value.strip():
        raise ValueError("Missing " + name)
    return value


issuer = setting("MODUX_ISSUER")
audience = setting("MODUX_AUDIENCE")
key = load_pem_public_key(Path(setting("MODUX_PUBLIC_KEY")).read_bytes())
if not isinstance(key, RSAPublicKey) or key.key_size < 2048:
    raise ValueError("Expected RSA public key of at least 2048 bits")
catalog = json.loads(Path(setting("MODUX_PERMISSIONS")).read_text(encoding="utf-8"))
positions = {}
for context, permission in [
<#list ops as op>
<#if op.access?has_content>
    ("${op.access.context}", "${op.access.permission}"),
</#if>
</#list>
]:
    bits = catalog[context]["bits"]
    if not isinstance(bits, list) or bits.count(permission) != 1:
        raise ValueError("Missing or ambiguous permission: " + permission)
    positions[context, permission] = bits.index(permission)


def contains(value, bit):
    if not isinstance(value, str) or len(value) > 8192 or not re.fullmatch(r"[a-zA-Z0-9_-]+", value):
        return False
    try:
        data = base64.urlsafe_b64decode(value + "=" * (-len(value) % 4))
    except ValueError:
        return False
    return (base64.urlsafe_b64encode(data).rstrip(b"=").decode() == value
            and bit // 8 < len(data) and bool(data[bit // 8] & (1 << (bit % 8))))


def permit(http: Request, context: str, permission: str, scope: str | None):
    unauthorized = HTTPException(401, "Authentication required", headers={"WWW-Authenticate": "Bearer"})
    header = http.headers.get("authorization", "")
    if not header.lower().startswith("bearer "):
        raise unauthorized
    try:
        claims = jwt.decode(header[7:], key, algorithms=["RS256"], issuer=issuer, audience=audience,
                            options={"require": ["iss", "aud", "exp", "sub"]})
        if not claims["sub"].strip() or type(claims["exp"]) is not int:
            raise unauthorized
    except (jwt.InvalidTokenError, ValueError, TypeError, OverflowError, AttributeError):
        raise unauthorized from None

    deny = HTTPException(403, "Permission denied")
    if scope is not None and not re.fullmatch(r"[a-z][a-z0-9_-]*:[a-z0-9_-]+", scope):
        raise deny
<#if (ops[0].durable.tenancy)??>
    tenant = setting("PGDATABASE")
    if claims.get("tenantId") != tenant or scope != "tenant:" + tenant:
        raise deny
</#if>
    areas = claims.get("perm")
    grants = areas.get(context) if isinstance(areas, dict) else None
    if not isinstance(grants, dict) or type(grants.get("v")) is not int or grants["v"] < 1:
        raise deny
    bit = positions[context, permission]
    if not (contains(grants.get("*"), bit) or (scope is not None and contains(grants.get(scope), bit))):
        raise deny
