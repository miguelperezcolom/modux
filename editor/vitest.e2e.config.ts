import { defineConfig } from 'vitest/config';

/** The editor in a real browser: `npm run e2e`. Uses the installed Chrome, or the browser in CHROME. */
export default defineConfig({ test: { include: ['e2e/**/*.e2e.ts'], testTimeout: 120_000, hookTimeout: 60_000 } });
