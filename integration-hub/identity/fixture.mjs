import { randomBytes, randomUUID } from 'node:crypto';
import { generateKeyPair, exportJWK, SignJWT } from 'jose';
import { calculatePKCECodeChallenge } from 'openid-client';
import { identities, server } from '../server.mjs';
import { openHub } from '../hub.mjs';
import { createIdentity } from './oidc.mjs';

export const issuer = 'https://identity.example';
export const origin = 'https://hub.example';
export const config = {
  issuer,
  origin,
  authorization_endpoint: issuer + '/authorize',
  token_endpoint: issuer + '/token',
  jwks_uri: issuer + '/keys',
  clientId: 'hub',
};
const random = () => randomBytes(32).toString('base64url');

export async function fixture(t) {
  const keys = await generateKeyPair('RS256');
  const jwk = { ...(await exportJWK(keys.publicKey)), alg: 'RS256', kid: 'one' };
  const env = {
    HUB_OIDC_COOKIE_KEY: random(),
    HUB_OIDC_CLIENT_SECRET: randomBytes(32).toString('hex'),
    HUB_TOKEN_WORKER: random(),
    HUB_TOKEN_METRICS: random(),
  };
  const hub = openHub(':memory:');
  t.after(() => hub.close());
  const codes = new Map();
  const diagnostics = [];
  const simulation = {};

  function authorize(url, payload = {}) {
    const params = new URL(url).searchParams;
    if (params.get('code_challenge_method') !== 'S256') throw new Error('PKCE required');
    const code = randomUUID();
    codes.set(code, { params, payload });
    const callback = new URL(params.get('redirect_uri'));
    callback.searchParams.set('state', params.get('state'));
    callback.searchParams.set('code', code);
    return callback;
  }

  async function transport(url, init) {
    if (url === config.jwks_uri && simulation.noKeys) return new Response(null, { status: 503 });
    if (url === config.jwks_uri) return Response.json({ keys: [jwk] });
    if (url !== config.token_endpoint) throw new Error('Unexpected endpoint');
    if (simulation.invalidClient)
      return Response.json(
        { error: 'invalid_client', error_description: 'private diagnostic' },
        { status: 400 },
      );
    const body = new URLSearchParams(init.body);
    const code = body.get('code');
    const grant = codes.get(code);
    codes.delete(code);
    const auth = 'Basic ' + Buffer.from('hub:' + env.HUB_OIDC_CLIENT_SECRET).toString('base64');
    if (
      !grant ||
      new Headers(init.headers).get('authorization') !== auth ||
      grant.params.get('code_challenge') !== (await calculatePKCECodeChallenge(body.get('code_verifier'))) ||
      grant.params.get('redirect_uri') !== body.get('redirect_uri')
    )
      return Response.json({ error: 'invalid_grant' }, { status: 400 });
    const timestamp = Math.floor(Date.now() / 1000);
    const id_token = await new SignJWT({
      iss: issuer,
      aud: 'hub',
      iat: timestamp,
      exp: timestamp + 300,
      sub: 'person-1',
      nonce: grant.params.get('nonce'),
      ...grant.payload,
    })
      .setProtectedHeader({ alg: 'RS256', kid: 'one' })
      .sign(simulation.signingKey || keys.privateKey);
    return Response.json({ token_type: 'Bearer', access_token: random(), id_token });
  }

  function replica(firstRole = 'operator', publicOrigin = origin) {
    const users = identities(
      [
        {
          id: 'north',
          integrations: [
            { id: 'erp', source: 'CRS', target: 'ERP', version: '1', owner: 'Sales', sloMs: 500 },
          ],
          principals: [
            { role: firstRole, subject: 'person-1' },
            { role: 'approver', subject: 'person-2' },
            { role: 'viewer', subject: 'person-3' },
            { role: 'metrics', actor: 'collector', tokenEnv: 'HUB_TOKEN_METRICS' },
            { role: 'worker', actor: 'erp-worker', tokenEnv: 'HUB_TOKEN_WORKER', integrationId: 'erp' },
          ],
        },
      ],
      env,
      (x) => x,
      issuer,
    );
    users.oidc = createIdentity({ ...config, origin: publicOrigin }, env, users.subjects, transport, (msg) =>
      diagnostics.push(msg),
    );
    return server(hub, users);
  }
  return { authorize, replica, env, diagnostics, simulation };
}
