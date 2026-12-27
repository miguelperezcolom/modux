import { html, nothing, type TemplateResult } from 'lit';
import { keyed } from 'lit/directives/keyed.js';
import { policiesFromModel, validatePolicy, type GatewayPolicy } from '../../../integration-hub/policy-contract.mjs';
import type { PropsHost } from './element-props.js';

const fields = [
  ['integrationId', 'Integration ID', 'booking.search'],
  ['source', 'Source', 'Booking'],
  ['target', 'Target', 'Availability'],
  ['version', 'Version', '1.0.0'],
  ['sloMs', 'P95 SLO (ms)', '750'],
  ['owner', 'Owner team', 'Reservations'],
  ['runbook', 'Runbook', 'OPS/BOOKING-1 (optional)'],
] as const;

/** Commit all policy fields in one model command. No gateway credentials enter the preview or export. */
export function integrationPolicyPanel({ model, run }: PropsHost, id: string) {
  const gateway = model.gateways?.find(g => g.id === id);
  if (!gateway) return nothing;
  const current = gateway.integrationPolicy;
  const set = (value?: GatewayPolicy) => run({
    kind: 'set-element-field', type: 'gateways', id, path: ['integrationPolicy'], value,
  });
  const apply = (event: SubmitEvent) => {
    event.preventDefault();
    const form = event.currentTarget as HTMLFormElement;
    const { integrationId, sloMs, ...rest } = Object.fromEntries(new FormData(form));
    const message = form.querySelector('output')!;
    try {
      const { id: key, ...values } = validatePolicy({ id: integrationId, sloMs: Number(sloMs), ...rest });
      if (model.gateways?.some(g => g !== gateway && g.integrationPolicy?.integrationId?.trim() === key)) {
        throw new Error('Another gateway already uses this integration ID.');
      }
      message.textContent = '';
      set({ integrationId: key, ...values });
    } catch (error) {
      message.textContent = (error as Error).message;
    }
  };

  let preview: TemplateResult | typeof nothing = nothing;
  if (current) {
    try {
      const policies = policiesFromModel(model);
      const json = JSON.stringify(policies, null, 2);
      const download = () => {
        const a = document.createElement('a');
        a.href = URL.createObjectURL(new Blob([json], { type: 'application/json' }));
        a.download = 'integration-policies.json';
        a.click();
        setTimeout(() => URL.revokeObjectURL(a.href), 1000);
      };
      preview = html`<div class="sec"><span>Applied policies (${policies.length})</span>
        <button type="button" @click=${download}>Export JSON</button></div>
        <textarea readonly aria-label="Integration policies JSON" rows="8" style="grid-column:1/-1;min-width:0"
          @focus=${(e: Event) => (e.target as HTMLTextAreaElement).select()} .value=${json}></textarea>`;
    } catch (error) {
      preview = html`<div class="hintx" role="alert">Cannot export the catalog. ${(error as Error).message}</div>`;
    }
  }

  return keyed(JSON.stringify([id, current]), html`
    <div class="sec"><span>Integration Hub policy</span>${current ? html`<button @click=${() => set()}>Remove policy</button>` : nothing}</div>
    <div class="hintx" style="color:#475569">Use the agent’s integration ID and team labels. Keep credentials and URLs out of this policy.</div>
    <form style="display:contents" @submit=${apply} @keydown=${(e: KeyboardEvent) => e.stopPropagation()}>
      ${fields.map(([name, label, example]) => html`
        <label for=${'policy-' + name}>${label}</label>
        <input id=${'policy-' + name} name=${name} placeholder=${example} ?required=${name !== 'runbook'}
          type=${name === 'sloMs' ? 'number' : 'text'} .value=${String(current?.[name] ?? '')} />`)}
      <output role="alert" style="grid-column:1/-1;color:#b91c1c"></output>
      <div class="sec"><span>Apply before exporting</span><button type="submit">Apply policy</button></div>
    </form>
    ${preview}`);
}
