import { describe, expect, it } from 'vitest';
import { runRequest } from '../host/run-request.js';
import { ModelStore } from '../store/store.js';

describe('runRequest', () => {
  it('has no environments beyond local when the model declares none', () => {
    const store = ModelStore.from({ projects: [{ id: 'p', name: 'P' }] });
    expect(runRequest(store)).toEqual({ outputPath: 'generated', environments: [] });
  });

  it('lists the environments that say where they deploy', () => {
    const store = ModelStore.from({
      projects: [{ id: 'p', outputPath: 'system' }],
      deployments: [{ id: 'd', environments: [
        { environment: 'DEV', deployTarget: 'KUBERNETES', kubernetesContext: 'kind-lab' },
        { environment: 'STAGING' },
        { environment: 'PROD', deployTarget: 'KUBERNETES', kubernetesContext: 'cloud', kubernetesNamespace: 'shop' },
      ] }],
    });
    expect(runRequest(store)).toEqual({ outputPath: 'system', environments: [
      { name: 'dev', context: 'kind-lab', namespace: undefined },
      { name: 'prod', context: 'cloud', namespace: 'shop' },
    ] });
  });
});
