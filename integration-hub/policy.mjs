import { pathToFileURL } from 'node:url';
import { existsSync, readFileSync, realpathSync } from 'node:fs';
import { policiesFromModel } from './policy-contract.mjs';
export { validatePolicy, policiesFromModel } from './policy-contract.mjs';

// Node 22.23+ resolves symlinks for main. Retain a fallback for older 23.x runtimes.
if (import.meta.main ?? (process.argv[1] && existsSync(process.argv[1]) &&
    import.meta.url === pathToFileURL(realpathSync(process.argv[1])).href)) {
  try {
    if (process.argv.length !== 3) throw new Error('Usage: node integration-hub/policy.mjs <gateway.json|model.json|->');
    let model;
    try {
      model = JSON.parse(readFileSync(process.argv[2] === '-' ? 0 : process.argv[2], 'utf8'));
    } catch {
      // JSON.parse can echo credentials from a malformed gateway file.
      throw new Error('Cannot read the model as JSON.');
    }
    console.log(JSON.stringify(policiesFromModel(model), null, 2));
  } catch (error) {
    console.error(error.message);
    process.exitCode = 1;
  }
}
