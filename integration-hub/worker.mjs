// Run beside the integration. No inbound port or arbitrary dispatch URL is required.
// The host application supplies an idempotent executor and owns the original data.
export async function processOne({ origin, token, execute, signal }) {
  const url = new URL(origin);
  if (
    url.origin !== origin ||
    (url.protocol !== 'https:' && !(url.protocol === 'http:' && url.hostname === '127.0.0.1'))
  )
    throw Error('Use an HTTPS origin or loopback HTTP');
  if (typeof execute !== 'function' || !token) throw Error('Missing executor or worker credential');
  async function post(path, data) {
    const timeout = AbortSignal.timeout(5000);
    const response = await fetch(origin + '/api/' + path, {
      method: 'POST',
      redirect: 'error',
      headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
      body: JSON.stringify(data),
      signal: signal ? AbortSignal.any([signal, timeout]) : timeout,
    });
    if (!response.ok) throw Error('Worker request failed: HTTP ' + response.status);
    return response.json();
  }
  const job = await post('claim', {});
  if (!job) return null;
  const { id, integrationId, type, resourceId, attempt, lease } = job;
  if (!['pause', 'resume', 'retry'].includes(type)) throw Error('Unexpected action');
  // On a timeout or unknown outcome, do not report failure or issue a second effect.
  // A later poll receives the same id and must recover the saved outcome.
  const result = await execute({ id, integrationId, type, resourceId, attempt }, signal);
  const { ok, errorCode, durationMs } = result;
  return post('actions/' + id + '/finish', { lease, ok, errorCode, durationMs });
}
