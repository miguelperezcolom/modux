export interface Target {
  desired?: string;
  versions?: string[];
  source?: string;
  observedAt?: string;
}

export function status({ desired, versions }: Target) {
  if (!versions) return 'UNKNOWN';
  if (!versions.length) return 'STOPPED';
  if (new Set(versions).size > 1) return 'MIXED';
  if (!desired) return 'RUNNING';
  return versions[0] === desired ? 'MATCH' : 'DRIFT';
}

const text = (value: unknown): value is string => typeof value === 'string' && !!value && value.trim() === value;
const instant = (s: string) => /^\d{4}-\d\d-\d\dT(?:[01]\d|2[0-3]):\d\d(?::\d\d(?:\.\d{1,9})?)?(?:Z|[+-]\d\d:\d\d)$/.test(s)
  && Number.isFinite(Date.parse(s)) && new Date(s.slice(0, 10)).toISOString().startsWith(s.slice(0, 10));

/** Keep exact environment labels. Never infer a stopped service from an absent observation. */
export function deploymentMatrix(ids: string[], json: string, modelEnvironments: string[] = []) {
  const snapshot = JSON.parse(json);
  if (!Array.isArray(snapshot?.environments) || !snapshot.environments.every(text)
      || !Array.isArray(snapshot.deployments)) throw new Error('Invalid snapshot');
  if (Object.keys(snapshot).some(k => !['deployments', 'environments'].includes(k))
      || !modelEnvironments.every(text) || new Set(modelEnvironments).size !== modelEnvironments.length
      || new Set(snapshot.environments).size !== snapshot.environments.length
      || new Set(ids).size !== ids.length) throw new Error('Invalid snapshot or duplicated labels');
  const environments = new Set<string>([...modelEnvironments, ...snapshot.environments]);
  const rows = new Map(ids.map(id => [id, new Map<string, Target>()]));
  for (const entry of snapshot.deployments) {
    const { serviceId, environment, desired, versions, observedAt, source } = entry;
    const row = rows.get(serviceId);
    if (!row || row.has(environment) || !environments.has(environment)
        || Object.keys(entry).some(k => !['serviceId', 'environment', 'desired', 'versions', 'observedAt', 'source'].includes(k))
        || (desired !== undefined && !text(desired)) || (source !== undefined && !text(source))
        || (versions !== undefined && (!Array.isArray(versions) || !versions.every(text) || new Set(versions).size !== versions.length))
        || ((versions !== undefined || observedAt !== undefined) && (!text(observedAt) || !instant(observedAt)))) {
      throw new Error('Invalid deployment');
    }
    row.set(environment, { desired, versions, observedAt, source });
  }
  return { environments: [...environments], rows };
}
