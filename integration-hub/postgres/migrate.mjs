import { openPostgres } from './store.mjs';
try {
  const hub = await openPostgres({ migrate: true });
  await hub.close();
  console.log('Integration Hub schema ready');
} catch {
  console.error('Unable to prepare Hub schema');
  process.exitCode = 1;
}
