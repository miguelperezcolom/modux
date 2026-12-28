/** Recorded ITIL evidence. Policy checks belong to the CI gate, never to the viewer. */
interface Scope {
  release: string;
  revision: string;
  serviceId: string;
  environment: string;
  version: string;
}

interface Control extends Scope {
  changeId: string;
  record: string;
  type: 'STANDARD' | 'NORMAL' | 'EMERGENCY';
  risk: 'LOW' | 'MEDIUM' | 'HIGH';
  activation: 'PLANNED' | 'INACTIVE' | 'ACTIVE' | 'ROLLED_BACK';
  authorization?: { decision: 'APPROVED' | 'DENIED'; by: string; at: string; reference: string };
  incidents: string[];
  rollbackTo?: string;
  review?: string;
}

interface Delivery extends Scope {
  changes: { record: string; key: string; approvedBy: string[]; rolloutComplete: boolean }[];
  versions?: string[];
  source?: string;
  observedAt?: string;
  status: string;
  review?: { repository: string; pullRequest: number; reviews: { login: string; reviewId: number; submittedAt: string }[] };
}

const text = (x: unknown) => typeof x === 'string' && x.length > 0 && x === x.trim();
const strings = (xs: string[]) => Array.isArray(xs) && xs.every(text) && new Set(xs).size === xs.length;
const positive = (n: number) => Number.isSafeInteger(n) && n > 0;
const only = (item: object, names: string) => Object.keys(item).every(k => names.split(' ').includes(k));
const release = (s?: string) => !!s && text(s) && /^[A-Za-z0-9][A-Za-z0-9._-]*$/.test(s);
const record = (s: string) => text(s) && /^[^/\\]+\.yaml$/.test(s);
const time = (s: string) => text(s) && /^\d{4}-\d\d-\d\dT(?:[01]\d|2[0-3]):[0-5]\d(?::[0-5]\d(?:\.\d{1,9})?)?(?:Z|[+-]\d\d:[0-5]\d)$/.test(s)
  && Number.isFinite(Date.parse(s)) && new Date(s.slice(0, 10)).toISOString().startsWith(s.slice(0, 10));
// Compare authorizations at the full precision accepted by the collector.
function ns(s: string) {
  const sub = (s.match(/\.(\d+)/)?.[1] ?? '').padEnd(9, '0').slice(3);
  return BigInt(Date.parse(s)) * 1000000n + BigInt(sub);
}
const validScope = (s: Scope) => release(s.release) && [s.serviceId, s.environment, s.version, s.revision].every(text)
  && /^[a-f0-9]{40}$/.test(s.revision);
const key = (s: Scope, file: string) => JSON.stringify([s.release, s.revision, s.serviceId, s.environment, file]);

export function itilControls(json: string): Control[] {
  const profile = JSON.parse(json);
  if (profile.schema !== 'modux.itil/v1' || !only(profile, 'schema changes')
      || !Array.isArray(profile.changes) || !profile.changes.length) throw Error('Invalid ITIL profile');
  const seen = new Set<string>();
  for (const c of profile.changes as Control[]) {
    const authorization = c.authorization;
    const id = key(c, c.record);
    if (!only(c, 'release revision serviceId environment version type risk activation changeId record authorization incidents rollbackTo review')
        || !validScope(c) || !record(c.record) || !text(c.changeId) || seen.has(id)
        || !['STANDARD', 'NORMAL', 'EMERGENCY'].includes(c.type)
        || !['LOW', 'MEDIUM', 'HIGH'].includes(c.risk) || (c.type === 'STANDARD' && c.risk !== 'LOW')
        || !['PLANNED', 'INACTIVE', 'ACTIVE', 'ROLLED_BACK'].includes(c.activation)
        || (c.activation === 'ROLLED_BACK' ? !release(c.rollbackTo) || c.rollbackTo === c.release : c.rollbackTo !== undefined)
        || !strings(c.incidents) || (c.review !== undefined && !text(c.review))
        || (authorization !== undefined && (!only(authorization, 'decision by at reference')
          || !['APPROVED', 'DENIED'].includes(authorization.decision)
          || !text(authorization.by) || !text(authorization.reference)
          || !time(authorization.at) || !authorization.at.endsWith('Z')))) throw Error('Invalid control');
    seen.add(id);
  }
  return profile.changes;
}

interface Evidence {
  delivery: Delivery;
  generatedAt: string;
  keys: string[];
  approvers: Set<string>;
  expires: number;
}

/** One release can bind several change keys from the same record to the same target. */
function evidenceIndex(json: string, now: number) {
  const report = JSON.parse(json);
  if (report.schema !== 'modux.delivery/v1' || !Array.isArray(report.entries) || !time(report.generatedAt)
    || Date.parse(report.generatedAt) > now || !positive(report.maxAgeSeconds) || report.maxAgeSeconds > 31536000) {
    throw Error('Invalid delivery report');
  }
  const index = new Map<string, Evidence>();
  const targets = new Set<string>();
  for (const e of report.entries as Delivery[]) {
    const id = JSON.stringify([e.release, e.serviceId, e.environment]);
    if (targets.has(id) || !validScope(e) || !Array.isArray(e.changes) || !e.changes.length
      || !['OBSERVED', 'UNKNOWN', 'STALE', 'MIXED', 'DRIFT', 'STOPPED', 'AMBIGUOUS'].includes(e.status)
      || (e.source !== undefined && !text(e.source))
      || (e.status === 'UNKNOWN' ? e.versions !== undefined || e.observedAt !== undefined
        : !strings(e.versions!) || !time(e.observedAt!) || ns(e.observedAt!) > ns(report.generatedAt))
      || (e.status === 'OBSERVED' && (e.versions?.length !== 1 || e.versions[0] !== e.version))
      || (e.review !== undefined && (!text(e.review.repository) || !positive(e.review.pullRequest)
        || !Array.isArray(e.review.reviews) || !e.review.reviews.length
        || !e.review.reviews.every(r => text(r.login) && positive(r.reviewId) && time(r.submittedAt)
          && ns(r.submittedAt) <= ns(report.generatedAt))))) throw Error('Invalid release');
    targets.add(id);
    const expires = e.observedAt ? Date.parse(e.observedAt) + report.maxAgeSeconds * 1000 : Infinity;
    const keys = new Set<string>();
    for (const c of e.changes) {
      if (!record(c.record) || !text(c.key) || keys.has(c.key) || !strings(c.approvedBy)
          || !c.approvedBy.length || typeof c.rolloutComplete !== 'boolean') throw Error('Invalid record');
      keys.add(c.key);
      const ref = key(e, c.record);
      const item: Evidence = index.get(ref) ?? { delivery: e, generatedAt: report.generatedAt, keys: [], approvers: new Set(), expires };
      item.keys.push(c.key);
      for (const name of c.approvedBy) item.approvers.add(name);
      index.set(ref, item);
    }
  }
  return index;
}

export function linkControls(controls: Control[], report?: string, now = Date.now()) {
  const index = report === undefined ? undefined : evidenceIndex(report, now);
  return controls.map(control => {
    const match = index?.get(key(control, control.record));
    const evidence = match?.delivery.version === control.version ? match : undefined;
    const observed = evidence?.delivery.observedAt;
    const authorization = control.authorization;
    const before = !!(observed && authorization && ns(observed) < ns(authorization.at));
    const search = [control.changeId, control.record, control.serviceId, control.environment, control.release,
      control.version, control.revision, control.type, control.risk, control.activation, authorization?.reference,
      control.rollbackTo, control.review, ...control.incidents, ...(evidence?.keys ?? [])].join(' ').toLowerCase();
    return { control, evidence, before, search };
  });
}
