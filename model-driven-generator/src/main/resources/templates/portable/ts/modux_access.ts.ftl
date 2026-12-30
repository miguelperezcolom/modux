// Local authorization for the Modux Access gateway contract.
import { readFileSync } from "node:fs";
import { importSPKI, jwtVerify, type JWTPayload } from "jose";

function setting(name: string): string {
  const value = process.env[name];
  if (!value?.trim()) throw new Error("Missing " + name);
  return value;
}

const issuer = setting("MODUX_ISSUER");
const audience = setting("MODUX_AUDIENCE");
const key = await importSPKI(readFileSync(setting("MODUX_PUBLIC_KEY"), "utf8"), "RS256");
if ((key.algorithm as RsaKeyAlgorithm).modulusLength < 2048) throw new Error("Expected at least 2048 bits");
const catalog = JSON.parse(readFileSync(setting("MODUX_PERMISSIONS"), "utf8"));
const positions = new Map<string, number>();
for (const [context, permission] of [
<#list ops as op>
<#if op.access?has_content>
  ["${op.access.context}", "${op.access.permission}"],
</#if>
</#list>
]) {
  const bits = catalog[context].bits;
  if (!Array.isArray(bits) || bits.filter(b => b === permission).length !== 1)
    throw new Error("Missing or ambiguous permission: " + permission);
  positions.set(context + ":" + permission, bits.indexOf(permission));
}

function contains(value: unknown, bit: number): boolean {
  if (typeof value !== "string" || value.length > 8192 || !/^[a-zA-Z0-9_-]+$/.test(value)) return false;
  const bytes = Buffer.from(value, "base64url");
  return bytes.toString("base64url") === value && !!(bytes[Math.floor(bit / 8)] & (1 << (bit % 8)));
}

export async function permit(header: string | undefined, context: string, permission: string, scope: string | null)
  : Promise<401 | 403 | null> {
  if (!header?.toLowerCase().startsWith("bearer ")) return 401;
  let claims: JWTPayload;
  try {
    ({ payload: claims } = await jwtVerify(header.slice(7), key, {
      issuer, audience, algorithms: ["RS256"], requiredClaims: ["sub", "exp"]
    }));
    if (typeof claims.sub !== "string" || !claims.sub.trim() || !Number.isSafeInteger(claims.exp)
        || (claims.iat !== undefined && claims.iat > Math.floor(Date.now() / 1000))) return 401;
  } catch {
    return 401;
  }

  if (scope !== null && !/^[a-z][a-z0-9_-]*:[a-z0-9_-]+$/.test(scope)) return 403;
<#if (ops[0].durable.tenancy)??>
  const tenant = setting("PGDATABASE");
  if (claims.tenantId !== tenant || scope !== "tenant:" + tenant) return 403;
</#if>
  const areas = claims.perm as Record<string, Record<string, unknown>> | undefined;
  const grants = areas?.[context];
  if (!grants || typeof grants.v !== "number" || !Number.isSafeInteger(grants.v) || grants.v < 1) return 403;
  const bit = positions.get(context + ":" + permission);
  if (bit === undefined) return 403;
  return contains(grants["*"], bit) || (scope !== null && contains(grants[scope], bit)) ? null : 403;
}
