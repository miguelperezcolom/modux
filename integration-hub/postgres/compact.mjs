import { openPostgres } from './store.mjs';
import { parseArgs } from 'node:util';
const { values } = parseArgs({
  options: {
    tenant: { type: 'string' },
    days: { type: 'string' },
    limit: { type: 'string', default: '500' },
    apply: { type: 'boolean', default: false },
  },
});
let hub;
try {
  hub = await openPostgres({ maintenance: true });
  console.log(
    JSON.stringify(
      await hub.compact({
        tenant: values.tenant,
        keepDays: Number(values.days),
        apply: values.apply,
        limit: Number(values.limit),
      }),
    ),
  );
} catch {
  console.error('Unable to run retention. Check policy, permissions and writer availability.');
  process.exitCode = 1;
} finally {
  await hub?.close();
}
