// Loaded only for configured deployments. No ID, refresh or access token reaches the browser.
import * as oidc from 'openid-client';
import { EncryptJWT, jwtDecrypt } from 'jose';
import { check, fields } from '../hub.mjs';

const loginCookie = '__Host-hub-login';
const sessionCookie = '__Host-hub-session';
const now = () => Math.floor(Date.now() / 1000);

function cookie(name, value, seconds) {
  return `${name}=${value}; Path=/; Max-Age=${seconds}; Secure; HttpOnly; SameSite=Lax`;
}
function singleCookie(req, name) {
  const values = (req.headers.cookie || '')
    .split(';')
    .map((s) => s.trim())
    .filter((s) => s.startsWith(name + '='));
  return values.length === 1 ? values[0].slice(name.length + 1) : undefined;
}

// Only log fixed categories. Provider messages may embed credentials, claims or callback URLs.
class ProviderKeysUnavailable extends Error {}
function failureReason(error, stage) {
  if (error instanceof ProviderKeysUnavailable || error?.cause instanceof ProviderKeysUnavailable)
    return 'provider_keys';
  if (error?.code === 'OAUTH_JWT_TIMESTAMP_CHECK_FAILED') return 'token_time';
  if (error?.code === 'OAUTH_KEY_SELECTION_FAILED') return 'provider_keys';
  if (error?.code === 'OAUTH_TIMEOUT') return 'provider_timeout';
  if (error instanceof oidc.ResponseBodyError && error.error === 'invalid_client') return 'client_auth';
  return stage;
}

export function createIdentity(config, env, subjects, transport = fetch, report = console.warn) {
  fields(config, ['issuer', 'authorization_endpoint', 'token_endpoint', 'jwks_uri', 'clientId', 'origin']);
  const { issuer, clientId, origin, ...endpoints } = config;
  for (const raw of [issuer, origin, ...Object.values(endpoints)]) {
    const url = new URL(raw);
    check(url.protocol === 'https:' && !url.username && !url.password && !url.search && !url.hash);
  }
  check(new URL(origin).origin === origin && subjects?.size);
  check(typeof clientId === 'string' && /^[!-~]{1,255}$/.test(clientId));
  const secret = env.HUB_OIDC_CLIENT_SECRET;
  const key = Buffer.from(env.HUB_OIDC_COOKIE_KEY || '', 'base64url');
  check(
    secret && key.length === 32 && key.toString('base64url') === env.HUB_OIDC_COOKIE_KEY,
    400,
    'Invalid OIDC credentials',
  );

  // Pin metadata, algorithm and callback in configuration, independent of forwarded and Host headers.
  const client = new oidc.Configuration(
    { issuer, ...endpoints },
    clientId,
    { id_token_signed_response_alg: 'RS256' },
    oidc.ClientSecretBasic(secret),
  );
  client[oidc.customFetch] = async (url, init) => {
    if (url !== endpoints.jwks_uri) return transport(url, init);
    try {
      const response = await transport(url, init);
      if (response.ok) return response;
      await response.body?.cancel();
    } catch {
      // Report only the category below.
    }
    throw new ProviderKeysUnavailable();
  };
  client.timeout = 5;
  oidc.enableNonRepudiationChecks(client);
  const redirect_uri = origin + '/auth/callback';

  function seal(purpose, data, expires) {
    return new EncryptJWT(data)
      .setProtectedHeader({ alg: 'dir', enc: 'A256GCM' })
      .setIssuer(origin)
      .setAudience(JSON.stringify([purpose, issuer, clientId]))
      .setIssuedAt()
      .setExpirationTime(expires)
      .encrypt(key);
  }

  async function unseal(req, purpose) {
    const value = singleCookie(req, purpose);
    if (!value) return;
    try {
      const { payload } = await jwtDecrypt(value, key, {
        issuer: origin,
        audience: JSON.stringify([purpose, issuer, clientId]),
        requiredClaims: ['iat', 'exp'],
        keyManagementAlgorithms: ['dir'],
        contentEncryptionAlgorithms: ['A256GCM'],
      });
      return payload;
    } catch {
      return undefined;
    }
  }

  async function current(req) {
    const data = await unseal(req, sessionCookie);
    const principal = subjects.get(data?.sub);
    if (principal && data.tenant === principal.tenant && data.role === principal.role)
      return { principal, binding: data.binding, expires: data.exp };
  }
  async function authenticate(req) {
    const active = await current(req);
    check(active && req.headers['x-hub-session'] === active.binding, 401, 'Please sign in again.');
    if (req.method !== 'GET') check(req.headers.origin === origin, 403, 'Invalid origin');
    return active.principal;
  }

  async function handle(req, res) {
    const redirect = (location, cookies) => {
      res.writeHead(303, { Location: location, 'Set-Cookie': cookies });
      res.end();
    };
    if (req.method === 'POST' && req.url === '/auth/logout') {
      await authenticate(req);
      res.writeHead(204, { 'Set-Cookie': [cookie(sessionCookie, '', 0), cookie(loginCookie, '', 0)] });
      return res.end();
    }
    check(req.method === 'GET', 404, 'Not found');
    if (req.url === '/auth/start') {
      const state = oidc.randomState();
      const nonce = oidc.randomNonce();
      const verifier = oidc.randomPKCECodeVerifier();
      const url = oidc.buildAuthorizationUrl(client, {
        redirect_uri,
        scope: 'openid',
        response_type: 'code',
        state,
        nonce,
        code_challenge_method: 'S256',
        code_challenge: await oidc.calculatePKCECodeChallenge(verifier),
      });
      const login = await seal(loginCookie, { state, nonce, verifier }, now() + 300);
      return redirect(url.href, [cookie(loginCookie, login, 300)]);
    }
    check(req.url.startsWith('/auth/callback?'), 404, 'Not found');
    const clear = cookie(loginCookie, '', 0);
    let stage = 'login_cookie';
    try {
      const login = await unseal(req, loginCookie);
      check(login);
      stage = 'authorization';
      const result = await oidc.authorizationCodeGrant(client, new URL(origin + req.url), {
        expectedState: login.state,
        expectedNonce: login.nonce,
        pkceCodeVerifier: login.verifier,
        idTokenExpected: true,
      });
      const claims = result.claims();
      const principal = subjects.get(claims.sub);
      const timestamp = now();
      stage = 'token_claims';
      const audiences = Array.isArray(claims.aud) ? claims.aud : [claims.aud];
      check(claims.iss === issuer && audiences.length === 1 && audiences[0] === clientId);
      check(claims.azp === undefined || claims.azp === clientId);
      stage = 'token_time';
      check(
        Number.isSafeInteger(claims.iat) && claims.iat <= timestamp + 30 && claims.iat >= timestamp - 300,
      );
      check(Number.isSafeInteger(claims.exp) && claims.exp > timestamp && claims.exp > claims.iat);
      stage = 'assignment';
      check(principal);
      stage = 'session';
      const expires = Math.min(timestamp + 900, claims.exp);
      const value = await seal(
        sessionCookie,
        {
          sub: claims.sub,
          role: principal.role,
          tenant: principal.tenant,
          binding: oidc.randomState(),
        },
        expires,
      );
      return redirect('/', [clear, cookie(sessionCookie, value, expires - timestamp)]);
    } catch (error) {
      report('Hub sign-in failed: ' + failureReason(error, stage));
      // Avoid reflecting codes, provider errors or token values. Remove callback parameters immediately.
      return redirect('/#sign-in-failed', [clear]);
    }
  }
  return {
    authenticate,
    handle,
    async session(req) {
      const active = await current(req);
      return {
        sso: true,
        binding: active?.binding,
        ttlSeconds: active ? Math.max(0, active.expires - now()) : undefined,
      };
    },
  };
}
