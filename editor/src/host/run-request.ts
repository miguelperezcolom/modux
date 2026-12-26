/** What the IDE needs to know of the model to run it: where the code goes and where it can be deployed. */

import type { ModelStore } from '../store/store.js';

export interface RunEnvironment {
  /** As `modux:deploy -Dmodux.env=` takes it. */
  name: string;
  /** The Kubernetes context, or nothing when it deploys to this machine's Docker. */
  context?: string;
  namespace?: string;
}

export interface RunRequest { outputPath: string; environments: RunEnvironment[] }

const text = (value: unknown) => (typeof value === 'string' && value ? value : undefined);

/** `local` is not listed: it always exists, whatever the model says. */
export function runRequest(store: ModelStore): RunRequest {
  const environments: RunEnvironment[] = [];
  for (const deployment of store.all('deployments')) {
    for (const env of (Array.isArray(deployment.environments) ? deployment.environments : []) as Record<string, unknown>[]) {
      const name = text(env.environment)?.toLowerCase();
      const context = text(env.kubernetesContext);
      if (!name || (!context && env.deployTarget !== 'DOCKER')) continue; // nowhere to deploy it
      environments.push(env.deployTarget === 'DOCKER' ? { name } : { name, context, namespace: text(env.kubernetesNamespace) });
    }
  }
  return { outputPath: text(store.all('projects')[0]?.outputPath) ?? 'generated', environments };
}
