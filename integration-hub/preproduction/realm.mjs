import { randomBytes, randomUUID, createHmac } from 'node:crypto';
export const random = () => randomBytes(32).toString('base64url');
export const roles = ['operator', 'approver', 'unassigned'];
export const people = roles.map((username) => ({
  username,
  id: randomUUID(),
  password: random(),
  seed: randomBytes(20).toString('hex'),
}));
export function realm(origin, secret) {
  return {
    realm: 'hub',
    enabled: true,
    sslRequired: 'all',
    accessTokenLifespan: 900,
    clients: [
      {
        clientId: 'hub',
        secret,
        standardFlowEnabled: true,
        publicClient: false,
        redirectUris: [origin + '/auth/callback'],
        attributes: { 'pkce.code.challenge.method': 'S256' },
      },
    ],
    users: people.map(({ username, id, password, seed }) => ({
      username,
      id,
      enabled: true,
      firstName: 'Test',
      lastName: username,
      email: username + '@example.invalid',
      emailVerified: true,
      credentials: [
        { type: 'password', value: password, temporary: false },
        {
          type: 'otp',
          userLabel: 'Disposable authenticator',
          secretData: JSON.stringify({ value: seed }),
          credentialData: JSON.stringify({
            subType: 'totp',
            digits: 6,
            counter: 0,
            period: 30,
            algorithm: 'HmacSHA1',
          }),
        },
      ],
    })),
  };
}
// Only the synthetic accounts created above use this local test authenticator.
export function code(person) {
  const step = Buffer.alloc(8);
  step.writeBigUInt64BE(BigInt(Math.floor(Date.now() / 30000)));
  const digest = createHmac('sha1', person.seed).update(step).digest();
  return String((digest.readUInt32BE(digest.at(-1) & 15) & 0x7fffffff) % 1000000).padStart(6, '0');
}
export function config(origin, issuer) {
  const base = issuer + '/protocol/openid-connect/';
  return {
    oidc: {
      origin,
      issuer,
      clientId: 'hub',
      authorization_endpoint: base + 'auth',
      token_endpoint: base + 'token',
      jwks_uri: base + 'certs',
    },
    tenants: Array.from({ length: 4 }, (_, i) => ({
      id: 'lab' + i,
      integrations: [
        { id: 'erp', owner: 'Ops', source: 'Sales', target: 'Finance', version: '1', sloMs: 250 },
      ],
      principals: [
        ...(i === 0 ? people.slice(0, 2).map((p) => ({ role: p.username, subject: p.id })) : []),
        ...['agent', 'worker'].map((role) => ({
          role,
          actor: role,
          integrationId: 'erp',
          tokenEnv: 'HUB_TOKEN_' + role.toUpperCase() + i,
        })),
      ],
    })),
  };
}
