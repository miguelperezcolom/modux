// Fixed names and validated policy IDs bound series count to configured integrations.
const gauges = [
  ['attempts_1h', 'Distinct attempts in the trailing hour.', (g) => g.volume],
  [
    'error_ratio_1h',
    'Fraction of failed or dead attempts in the trailing hour.',
    (g) => (g.volume ? g.errorRate : null),
  ],
  [
    'duration_p95_1h_seconds',
    'Reported attempt duration at p95 in the trailing hour.',
    (g) => (g.volume ? g.p95Ms / 1000 : null),
  ],
  ['objective_seconds', 'Configured duration objective.', (g) => g.sloMs / 1000],
  ['pending', 'Pending messages under the configured management policy.', (g) => g.pending],
  ['unresolved', 'Messages with an unresolved fault.', (g) => g.failures],
  ['paused', 'One when the executor has confirmed a pause.', (g) => Number(g.paused)],
];

export function exposition(integrations) {
  const lines = [];
  for (const [suffix, description, value] of gauges) {
    const name = 'modux_hub_' + suffix;
    lines.push('# HELP ' + name + ' ' + description, '# TYPE ' + name + ' gauge');
    for (const g of integrations) {
      const sample = value(g);
      if (sample === null) continue;
      if (!Number.isFinite(sample) || !/^[A-Za-z][A-Za-z0-9_.-]{0,119}$/.test(g.id))
        throw Error('Invalid metric');
      lines.push(name + '{integration="' + g.id + '"} ' + sample);
    }
  }
  return lines.join('\n') + '\n';
}
