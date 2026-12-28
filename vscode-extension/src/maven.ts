/** What Maven is asked to do. The model names versions and environments: they reach a shell, so they are looked at. */
import * as fs from 'node:fs';
import * as path from 'node:path';
import type { Environment } from './session.ts';

export const FINDINGS = 'target/modux-findings.json';

export interface Command { dir: string; command: string; args: string[] }

const word = (text: string) => {
  if (!/^[A-Za-z0-9][A-Za-z0-9._-]*$/.test(text)) throw new Error(`'${text}' is not a valid name`);
  return text;
};

function maven(dir: string, ...args: string[]): Command {
  const windows = process.platform === 'win32', wrapper = path.join(dir, windows ? 'mvnw.cmd' : 'mvnw');
  return { dir, command: fs.existsSync(wrapper) ? wrapper : 'mvn', args: ['-B', ...args] };
}

export const check = (dir: string) => maven(dir, 'modux:validate', '-Dmodux.validateOnly=true', `-Dmodux.report=${path.join(dir, FINDINGS)}`);

export const changes = (dir: string, release?: string) =>
  maven(dir, 'modux:generate', 'modux:changes', '-Dmodux.changes.fail=false', ...(release ? [`-Dmodux.changes.release=${word(release)}`] : []));

/** One Maven run, so a model that does not validate never gets deployed. */
export const deploy = (dir: string, { name }: Environment) => maven(dir, 'modux:validate', 'modux:generate', 'modux:deploy', `-Dmodux.env=${word(name)}`);

/** `stop`, not `down`: the next run finds its data. */
export const stop = (output: string): Command => ({ dir: output, command: 'docker', args: ['compose', '-f', 'docker-compose.yml', 'stop'] });
