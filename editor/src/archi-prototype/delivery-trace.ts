import { instant, type deploymentMatrix, type Target } from './deployments.js';

interface Change {
  record: string;
  key: string;
  approvedBy: string[];
  rolloutComplete: boolean;
}

interface Review {
  repository: string;
  pullRequest: number;
  reviews: { login: string; reviewId: number; submittedAt: string }[];
}

interface Entry extends Target {
  serviceId: string;
  environment: string;
  release: string;
  revision: string;
  version: string;
  changes: Change[];
  review?: Review;
  status: string;
}

interface Report {
  schema: string;
  generatedAt: string;
  maxAgeSeconds: number;
  entries: Entry[];
}

const text = (x: unknown) => typeof x === 'string' && x.length > 0 && x.trim() === x;
const positive = (n: number) => Number.isSafeInteger(n) && n > 0;
const timestamp = (s: string) => text(s) && instant(s);
// The collector uses microseconds, including at the exact age limit.
function micros(s: string) {
  const sub = (s.match(/\.(\d+)/)?.[1] ?? '').padEnd(6, '0').slice(3, 6);
  return BigInt(Date.parse(s)) * 1000n + BigInt(sub);
}
const validChange = (c: Change) => text(c.record) && /^[^/\\]+\.yaml$/.test(c.record)
  && text(c.key) && typeof c.rolloutComplete === 'boolean'
  && Array.isArray(c.approvedBy) && c.approvedBy.length > 0 && c.approvedBy.every(text)
  && new Set(c.approvedBy).size === c.approvedBy.length;

function validReview(r: Review, generated: bigint, names: Set<string>) {
  if (!text(r.repository) || !positive(r.pullRequest) || !Array.isArray(r.reviews)
      || !r.reviews.every(v => text(v.login) && positive(v.reviewId) && timestamp(v.submittedAt)
        && micros(v.submittedAt) <= generated)) return false;
  const reviewers = new Set(r.reviews.map(v => v.login.toLowerCase()));
  return reviewers.size === names.size && reviewers.size === r.reviews.length
    && new Set(r.reviews.map(v => v.reviewId)).size === reviewers.size
    && r.reviews.every(v => names.has(v.login.toLowerCase()));
}

function sameObservation(e: Entry, current: Target = {}) {
  return e.observedAt === current.observedAt && e.source === current.source
    && JSON.stringify(e.versions) === JSON.stringify(current.versions);
}

const artifact = (e: Entry) => JSON.stringify([e.serviceId, e.environment, e.version]);

/** Compare the release binding with the observed versions, never with desired configuration. */
function outcome(e: Entry, collisions: Set<string>, generated: bigint, ageMs: number) {
  if (!e.versions) return 'UNKNOWN';
  const observed = micros(e.observedAt!);
  if (observed > generated) throw Error('Future observation');
  if (generated - observed > BigInt(ageMs) * 1000n) return 'STALE';
  if (!e.versions.length) return 'STOPPED';
  if (e.versions.length > 1) return 'MIXED';
  if (e.versions[0] !== e.version) return 'DRIFT';
  return collisions.has(artifact(e)) ? 'AMBIGUOUS' : 'OBSERVED';
}

/** Reject a mismatched report independently of the read-only deployment matrix. */
export function deliveryTrace(json: string, matrix: ReturnType<typeof deploymentMatrix>, now = Date.now()) {
  const report: Report = JSON.parse(json);
  if (report.schema !== 'modux.delivery/v1' || !timestamp(report.generatedAt)
      || !positive(report.maxAgeSeconds) || report.maxAgeSeconds > 31536000
      || !Array.isArray(report.entries) || !report.entries.length) throw Error('Invalid delivery trace');
  const generated = micros(report.generatedAt);
  if (Date.parse(report.generatedAt) > now) throw Error('Future delivery trace');
  const ageMs = report.maxAgeSeconds * 1000;
  const releases = new Map<string, { revision: string; review?: Review; names: Set<string>; targets: Set<string>; changes: Map<string, string> }>();
  const seen = new Set<string>(), collisions = new Set<string>();
  for (const e of report.entries) {
    const row = matrix.rows.get(e.serviceId);
    if (!row || !text(e.environment) || !text(e.release) || !text(e.version)
        || !text(e.revision) || !/^[0-9a-f]{40}$/.test(e.revision)
        || !sameObservation(e, row.get(e.environment)) || (e.versions === undefined) !== (e.observedAt === undefined)
        || !Array.isArray(e.changes) || !e.changes.length || !e.changes.every(validChange)) throw Error('Invalid release');
    const group = releases.get(e.release) ??
      { revision: e.revision, review: e.review, names: new Set<string>(), targets: new Set<string>(), changes: new Map<string, string>() };
    const target = JSON.stringify([e.serviceId, e.environment]);
    if (group.targets.has(target) || group.revision !== e.revision
        || JSON.stringify(group.review) !== JSON.stringify(e.review)) throw Error('Inconsistent release');
    group.targets.add(target);
    const keys = new Set<string>();
    for (const c of e.changes) {
      const details = JSON.stringify([c.record, c.approvedBy, c.rolloutComplete]);
      if (keys.has(c.key) || (group.changes.has(c.key) && group.changes.get(c.key) !== details)) {
        throw Error('Inconsistent change');
      }
      keys.add(c.key);
      group.changes.set(c.key, details);
      for (const name of c.approvedBy) group.names.add(name.toLowerCase());
    }
    releases.set(e.release, group);
    const key = artifact(e);
    if (seen.has(key)) collisions.add(key);
    seen.add(key);
  }
  for (const { review, names } of releases.values()) {
    if (review !== undefined && !validReview(review, generated, names)) throw Error('Inconsistent review evidence');
  }
  const rows = report.entries.flatMap(entry => {
    const status = outcome(entry, collisions, generated, ageMs);
    if (status !== entry.status) throw Error('Observation disagrees with report');
    const observed = entry.observedAt ? micros(entry.observedAt) : undefined;
    const beforeReview = observed !== undefined && !!entry.review?.reviews.some(v => micros(v.submittedAt) > observed);
    const expires = observed !== undefined ? Date.parse(entry.observedAt!) + ageMs : Infinity;
    return entry.changes.map(change => ({ entry, change, status, expires, beforeReview }));
  });
  return { generatedAt: report.generatedAt, rows };
}
