const $ = (id) => document.getElementById(id);
const esc = (value) =>
  String(value ?? '').replace(
    /[&<>"']/g,
    (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c],
  );
const number = (n) => (Number.isFinite(n) ? n.toLocaleString('en-US') : '—');
const percent = (n) =>
  Number.isFinite(n) && n >= 0 && n <= 1
    ? (n * 100).toLocaleString('en-US', { maximumFractionDigits: 2 }) + '%'
    : '—';
const time = (date) => esc(date.slice(0, 19).replace('T', ' ') + ' UTC');
const badge = (status) => `<span class="badge ${esc(status)}">${esc(status)}</span>`;
const button = (action, label, id = '', style = '') =>
  `<button class="${style}" data-do="${action}" data-id="${esc(id)}">${esc(label)}</button>`;
const link = (action, text, id) => button(action, text, id, 'link');
const fields = (pairs) =>
  `<dl>${pairs
    .map(([label, value]) => `<dt>${label}</dt><dd>${esc(value ?? '') || '—'}</dd>`)
    .join('')}</dl>`;
const sections = {
  dashboard: ['Overview', 'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z'],
  integrations: ['Topology', 'M9 2h6v6H9z M12 8v5M5 16v-3h14v3 M2 16h6v6H2z M16 16h6v6h-6z'],
  messages: ['Messages', 'M3 5h18v14H3z M3 6l9 7 9-7'],
  incidents: ['Incidents', 'M12 3 2 21h20z M12 10v4m0 3v1'],
  actions: ['Approvals', 'M4 5l8-3 8 3v7q0 6-8 10-8-4-8-10z M8 12l3 3 5-6'],
};
const statuses = {
  integrations: ['healthy', 'degraded', 'critical', 'paused', 'idle'],
  messages: ['delivered', 'pending', 'failed', 'dead'],
  incidents: ['open', 'acknowledged', 'resolved'],
  actions: ['requested', 'approved', 'running', 'completed', 'failed', 'rejected'],
};
const pageSize = 12;
let binding, expiry;
let token = '',
  state,
  session = 0,
  loading = false,
  sending = false,
  confirmation;
let section = 'dashboard',
  page = 0,
  query = '',
  status = '',
  route = '',
  exact;
const byId = (collection, id) => state[collection].find((item) => item.id === id);
const count = (collection, value) => state[collection].filter((item) => item.status === value).length;
const latest = (id) => state.messages.filter((m) => m.id === id).sort((a, b) => b.attempt - a.attempt)[0];
const routeLabel = (id) => {
  const item = byId('integrations', id);
  return item ? item.source + ' → ' + item.target : id;
};

function navigate(next, filter = {}) {
  section = next;
  query = filter.query || '';
  status = filter.status || '';
  route = filter.route || '';
  exact = filter.exact;
  page = 0;
  $('dialog').close();
  $('title').textContent = sections[next][0];
  document.title = sections[next][0] + ' · Modux Integration Hub';
  $('feedback').textContent = '';
  $('filters').innerHTML =
    section === 'dashboard'
      ? ''
      : `
    ${exact ? button('clear-exact', (exact.field === 'correlationId' ? 'Correlation ID: ' : 'Error code: ') + exact.value + ' ×') : ''}
    <input type="search"  aria-label="Search" id="search" placeholder="${
      section === 'messages'
        ? 'Operation, message, correlation or trace ID'
        : 'Search ' + sections[section][0].toLowerCase()
    }" value="${esc(query)}">
    ${
      ['messages', 'incidents'].includes(section)
        ? '<select aria-label="Integration" id="route"></select>'
        : ''
    }
    <select aria-label="Status" id="status"><option value="">All statuses</option>
      ${statuses[section].map((s) => `<option value="${s}">${s[0].toUpperCase() + s.slice(1)}</option>`).join('')}
    </select>${button('reset', 'Reset')}`;
  if ($('status')) $('status').value = status;
  render();
  $('title').focus({ preventScroll: true });
  window.scrollTo(0, 0);
}

function render() {
  $('tenant').textContent = state.tenant;
  $('identity').innerHTML = `<b>${esc(state.actor)}</b><small>${esc(state.role)}</small>`;
  $('updated').textContent = 'Updated ' + state.now.slice(11, 19) + ' UTC';
  const counts = { incidents: count('incidents', 'open'), actions: count('actions', 'requested') };
  document.querySelector('nav').innerHTML = Object.entries(sections)
    .map(
      ([key, [title, path]]) =>
        `<button data-do="nav" data-id="${key}" ${key === section ? 'aria-current="page"' : ''}>
       <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round" aria-hidden="true"><path d="${path}"/></svg>
       ${title}${counts[key] ? `<span>${counts[key]}</span>` : ''}</button>`,
    )
    .join('');
  if ($('route')) {
    const ids = new Set(state.integrations.map((i) => i.id));
    if (route) ids.add(route);
    $('route').innerHTML =
      '<option value="">All integrations</option>' +
      Array.from(ids, (id) => `<option value="${esc(id)}">${esc(id)}</option>`).join('');
    $('route').value = route;
  }
  renderContent();
}

// Count actual observations returned in this snapshot. Policy metrics can cover more history.
function traffic() {
  const bins = Array.from({ length: 12 }, () => [0, 0, 0]);
  for (const message of state.messages) {
    const age = Date.parse(state.now) - Date.parse(message.occurredAt);
    if (age < 0 || age >= 3600000) continue;
    const bin = bins[11 - Math.floor(age / 300000)];
    bin[message.status === 'delivered' ? 0 : message.status === 'pending' ? 1 : 2]++;
  }
  const peak = Math.max(1, ...bins.map((bin) => bin.reduce((a, b) => a + b)));
  const bars = bins
    .map((bin, i) => {
      let y = 124;
      const label = `${60 - i * 5}–${55 - i * 5} minutes ago: ${bin[0]} delivered, ${bin[1]} pending, ${bin[2]} failed or dead`;
      return `<g><title>${label}</title>${bin
        .map((n, j) => {
          const height = (118 * n) / peak;
          y -= height;
          return `<rect x="${i * 40 + 6}" y="${y}" width="28" height="${height}" fill="${['#0d9986', '#ccd5e2', '#d64358'][j]}"/>`;
        })
        .join('')}</g>`;
    })
    .join('');
  return `<section class="panel"><div class="bar"><h2>Message attempts</h2><small>5 min bins · Scale to ${number(peak)}</small></div>
    <small>Available attempts in the last hour</small>
    <svg role="img" aria-label="Attempt counts in five-minute intervals" class="traffic" viewBox="0 0 480 130" preserveAspectRatio="none">
      <path d="M0 6H480M0 65H480M0 124H480" stroke="#dce4ec"/>${bars}</svg>
    <div class="axis"><small>1h ago</small><small>30m ago</small><small>Now</small></div>
    <span class="key">Delivered</span><span class="key issues">Failed or dead</span><small>Gray bars show pending attempts</small></section>`;
}

function health() {
  const total = state.integrations.length;
  let offset = 0;
  const rings = statuses.integrations.map((s, i) => {
    const length = (count('integrations', s) * 100) / (total || 1);
    const arc = `<circle cx="60" cy="60" r="52" pathLength="100" stroke="${['#0d9986', '#f4ac37', '#d64358', '#4370bf', '#94a4b8'][i]}"
      stroke-dasharray="${length} ${100 - length}" stroke-dashoffset="${-offset}" transform="rotate(-90 60 60)"/>`;
    offset += length;
    return arc;
  });
  return `<section class="panel"><h2>Integration health</h2><small>Choose a status to explore the topology</small>
    <div class="health"><svg viewBox="0 0 120 120" aria-hidden="true">
      <g fill="none" stroke-width="12"><circle cx="60" cy="60" r="52" stroke="#ebeff4"/>${rings.join('')}</g>
      <text x="60" y="61" text-anchor="middle" font-size="24" font-weight="650" fill="#15263c">${total}</text>
      <text x="60" y="77" text-anchor="middle" font-size="10" fill="#56697f">Integrations</text></svg>
      <div class="legend">${statuses.integrations
        .map(
          (s) => `<button data-do="health" data-id="${s}">${badge(s)} ${count('integrations', s)}</button>`,
        )
        .join('')}</div>
    </div></section>`;
}

function table(title, columns, rows, more = '') {
  return `<section class="panel list"><div class="bar"><h2>${title}</h2>${more}</div>${
    rows.length
      ? `<table><thead><tr>${columns.map((c) => `<th scope="col">${c}</th>`).join('')}</tr></thead><tbody>
      ${rows.map((row) => `<tr>${row.map((cell, i) => `<td data-label="${columns[i]}"><div>${cell}</div></td>`).join('')}</tr>`).join('')}
    </tbody></table>`
      : '<p class="empty">No records to display.</p>'
  }</section>`;
}

function dashboard() {
  const integrations = state.integrations;
  // A partial total would understate traffic or the unresolved backlog.
  const sum = (key) =>
    integrations.every((i) => Number.isFinite(i[key]))
      ? integrations.reduce((a, i) => a + i[key], 0)
      : undefined;
  const metric = (key, title, n, description, style = '') =>
    `<button class="panel ${style}" data-do="metric" data-id="${key}">${title}<b>${number(n)}</b><small>${description}</small></button>`;
  const priority = ['critical', 'degraded', 'paused', 'healthy', 'idle'];
  const sorted = integrations
    .slice()
    .sort((a, b) => priority.indexOf(a.status) - priority.indexOf(b.status) || b.pending - a.pending);
  return `<div class="metrics">
      ${metric('messages', 'Volume', sum('volume'), 'Last 60 minutes', 'good')}
      ${metric('integrations', 'Pending', sum('pending'), 'Latest unresolved')}
      ${metric('incidents', 'Open incidents', count('incidents', 'open'), 'Needs triage', count('incidents', 'open') ? 'warn' : '')}
      ${metric('actions', 'Approval requests', count('actions', 'requested'), 'Awaiting decision')}
    </div><div class="overview">${traffic()}${health()}</div>
    ${table(
      'Integrations',
      ['Integration', 'Status', 'Volume · 1h', 'P95', 'Error rate', 'Pending'],
      sorted
        .slice(0, 8)
        .map((i) => [
          link('integration', i.id, i.id) + `<small>${esc(routeLabel(i.id))}</small>`,
          badge(i.status),
          number(i.volume),
          number(i.p95Ms) + ' ms',
          percent(i.errorRate),
          number(i.pending),
        ]),
      link('nav', 'View topology →', 'integrations'),
    )}`;
}

function renderContent() {
  if (section === 'dashboard') {
    $('content').innerHTML = dashboard();
    return;
  }
  const filtered = state[section].filter(
    (item) =>
      (!status || item.status === status) &&
      (!route || item.integrationId === route) &&
      (!exact || item[exact.field] === exact.value) &&
      (!query ||
        Object.values(item).some((value) =>
          String(value).toLowerCase().includes(query.trim().toLowerCase()),
        )),
  );
  const pages = Math.ceil(filtered.length / pageSize);
  page = Math.max(0, Math.min(page, pages - 1));
  const rows = filtered.slice(page * pageSize, (page + 1) * pageSize);
  const title = sections[section][0] + ' · ' + number(filtered.length);
  const pager =
    pages > 1
      ? `<div class="pager">${page ? button('prev', 'Previous') : '<span></span>'}
    <span>Page ${page + 1} of ${pages}</span>${page + 1 < pages ? button('next', 'Next') : '<span></span>'}</div>`
      : '';
  let html;
  if (section === 'integrations') {
    html = `<h2>${title}</h2><div class="routes">${
      rows
        .map(
          (i) => `
      <section class="panel route"><div class="bar">${link('integration', i.id, i.id)}${badge(i.status)}</div>
        <div class="path"><b>${esc(i.source)}</b><span>→</span><b>${esc(i.target)}</b></div>
        <small>${esc(i.owner)} · ${esc(i.version)}</small>
        <div class="bar">P95 ${number(i.p95Ms)} ms / ${number(i.sloMs)} ms SLO <b>${percent(i.errorRate)} errors</b></div>
        <div class="bar">${link('route', number(i.volume) + ' volume · 1h', i.id)}<span>${number(i.pending)} pending</span></div>
      </section>`,
        )
        .join('') || '<p class="panel empty">No integrations match.</p>'
    }</div>`;
  } else if (section === 'messages') {
    html = table(
      title,
      ['Operation', 'Integration', 'Status', 'Attempt', 'Duration', 'Observed'],
      rows.map((m) => [
        link('message', m.operation, m.id + ':' + m.attempt) + `<small>${esc(m.id)}</small>`,
        link('integration', m.integrationId, m.integrationId),
        badge(m.status) + `<small>${esc(m.errorCode)}</small>`,
        number(m.attempt),
        number(m.durationMs) + ' ms',
        time(m.occurredAt),
      ]),
    );
  } else if (section === 'incidents') {
    html = table(
      title,
      ['Incident', 'Integration', 'Status', 'Count', 'Assignee', 'Opened'],
      rows.map((i) => [
        link('incident', i.errorCode || 'Unknown', i.id) + `<small>${esc(i.id)}</small>`,
        link('integration', i.integrationId, i.integrationId),
        badge(i.status),
        number(i.count),
        esc(i.assignee) || 'Unassigned',
        time(i.openedAt),
      ]),
    );
  } else {
    html = table(
      title,
      ['Request', 'Resource', 'Status', 'Requested by', 'Reviewed by', 'Created'],
      rows.map((a) => [
        link('action', a.type, a.id) + `<small>${esc(a.id)}</small>`,
        esc(a.resourceId),
        badge(a.status),
        esc(a.actor),
        esc(a.approver) || '—',
        time(a.createdAt),
      ]),
    );
  }
  $('content').innerHTML = html + pager;
}

function modal(title, content) {
  $('detail').innerHTML = `<h2 id="detailTitle">${esc(title)}</h2>${content}`;
  $('dialogError').textContent = '';
  if (!$('dialog').open) $('dialog').showModal();
  $('dialog').scrollTop = 0;
  $('dialog').querySelector('.close').focus();
}

function controls(type, id, integration) {
  if (state.role !== 'operator') return '';
  if (integration?.managed === false) return '<small>Monitoring only. No control worker configured.</small>';
  const queued = state.actions.find(
    (a) =>
      ['requested', 'approved', 'running'].includes(a.status) &&
      a.integrationId === integration.id &&
      (a.type === 'pause' || a.type === 'resume' || (type === 'retry' && a.resourceId === id)),
  );
  return queued
    ? link('action', 'View queued ' + queued.type, queued.id)
    : button(type, 'Request ' + type, id, 'primary');
}

function integration(id) {
  const i = byId('integrations', id);
  if (!i) return modal('Integration unavailable', '<p>This integration is outside the current snapshot.</p>');
  modal(
    id,
    badge(i.status) +
      fields([
        ['Source', i.source],
        ['Target', i.target],
        ['Version', i.version],
        ['Owner', i.owner],
        ['Runbook', i.runbook],
        ['P95 / SLO', number(i.p95Ms) + ' / ' + number(i.sloMs) + ' ms'],
        ['Errors', percent(i.errorRate)],
        ['Pending', number(i.pending)],
        ['Volume · 1h', number(i.volume)],
      ]) +
      `<div class="buttons">${button('route', 'Messages', id)}${button('issues', 'Incidents', id)}
    ${controls(i.paused ? 'resume' : 'pause', id, i)}</div>`,
  );
}

function message(key) {
  const m = state.messages.find((item) => item.id + ':' + item.attempt === key);
  const i = byId('integrations', m.integrationId);
  const attempts = state.messages.filter((item) => item.id === m.id).sort((a, b) => b.attempt - a.attempt);
  const retryable = i && !i.paused && attempts[0] === m && ['failed', 'dead'].includes(m.status);
  modal(
    m.operation,
    badge(m.status) +
      fields([
        ['Message ID', m.id],
        ['Integration', m.integrationId],
        ['Observed', time(m.occurredAt)],
        ['Attempt', number(m.attempt)],
        ['Duration', number(m.durationMs) + ' ms'],
        ['Error', m.errorCode],
        ['Correlation ID', m.correlationId],
        ['Trace ID', m.traceId],
      ]) +
      `<h3>Available attempts</h3>${attempts
        .map(
          (item) =>
            `<div>${link('message', '#' + number(item.attempt) + ' · ' + item.status + ' · ' + time(item.occurredAt), m.id + ':' + item.attempt)}</div>`,
        )
        .join('')}
    <div class="buttons">${m.correlationId ? button('related', 'Same correlation', m.correlationId) : ''}
      ${button('integration', 'Integration', m.integrationId)}
      ${retryable ? controls('retry', m.id, i) : ''}</div>`,
  );
}

function incident(id) {
  const i = byId('incidents', id);
  const policy = byId('integrations', i.integrationId);
  modal(
    i.errorCode || 'Incident',
    badge(i.status) +
      fields([
        ['Incident', id],
        ['Integration', i.integrationId],
        ['Unresolved', i.count],
        ['Assignee', i.assignee],
        ['Opened', time(i.openedAt)],
        ['Owner', policy?.owner],
        ['Runbook', policy?.runbook],
      ]) +
      `<div class="buttons">${i.errorCode && i.integrationId ? button('affected', 'Matching attempts', id) : ''}
    ${i.status === 'open' && state.role === 'operator' ? button('acknowledge', 'Acknowledge', id, 'primary') : ''}</div>`,
  );
}

function action(id) {
  const a = byId('actions', id);
  const audit = (state.audit || []).filter((entry) => entry.actionId === id).sort((x, y) => x.seq - y.seq);
  const m = a.type === 'retry' && latest(a.resourceId);
  const canDecide = a.status === 'requested' && state.role === 'approver' && a.actor !== state.actor;
  modal(
    'Request · ' + a.type,
    badge(a.status) +
      fields([
        ['Action ID', id],
        ['Integration', a.integrationId],
        ['Resource', a.resourceId],
        ['Requested by', a.actor],
        ['Reviewed by', a.approver],
        ['Created', time(a.createdAt)],
      ]) +
      `<h3>Audit history</h3>${
        audit
          .map(
            (entry) => `<p>${badge(entry.status)} ${esc(entry.actor)}
       <small>${time(entry.at)}</small></p>`,
          )
          .join('') || '<small>No audit entries in this snapshot.</small>'
      }
    <div class="buttons">${m ? button('message', 'Latest attempt', m.id + ':' + m.attempt) : button('integration', 'Integration', a.integrationId)}
      ${canDecide ? button('approve', 'Approve', id, 'primary') + button('reject', 'Reject', id) : ''}</div>`,
  );
}

function confirm(type, id) {
  const decision = ['approve', 'reject'].includes(type);
  const request = decision && byId('actions', id);
  const actionType = request ? request.type : type;
  const target = request ? request.resourceId : id;
  const title = type[0].toUpperCase() + type.slice(1) + (decision ? ' ' + actionType : '');
  const effect =
    type === 'reject'
      ? 'Reject this request without running it.'
      : type === 'approve'
        ? 'Authorize the worker to execute this request.'
        : type === 'acknowledge'
          ? 'This immediately assigns the incident to you.'
          : 'A different approver must authorize this request before a worker can run it.';
  confirmation = {
    endpoint: decision ? '/api/actions/' + encodeURIComponent(id) + '/' + type : '/api/actions',
    body: decision ? {} : { type, resourceId: id },
    key: crypto.randomUUID(),
  };
  modal(
    title + '?',
    fields([
      ['Workspace', state.tenant],
      ['Acting as', state.actor],
      ['Action', actionType],
      ['Resource', target],
      ...(request
        ? [
            ['Requested by', request.actor],
            ['Integration', request.integrationId],
          ]
        : []),
    ]) +
      `<p>${effect}</p><div class="buttons">${button('submit', 'Confirm ' + type, '', 'primary')}${button('close', 'Cancel')}</div>`,
  );
}

function notify(text, error = false) {
  $('feedback').textContent = text;
  $('feedback').classList.toggle('error', error);
}

function disconnect() {
  session++;
  binding = undefined;
  clearTimeout(expiry);
  token = '';
  state = undefined;
  confirmation = undefined;
  loading = false;
  sending = false;
  query = '';
  status = '';
  route = '';
  exact = undefined;
  $('dialog').close();
  for (const id of [
    'content',
    'filters',
    'detail',
    'identity',
    'tenant',
    'feedback',
    'updated',
    'dialogError',
    'loginError',
  ]) {
    $(id).replaceChildren();
  }
  document.querySelector('nav').replaceChildren();
  $('console').hidden = true;
  $('welcome').hidden = false;
  $('token').value = '';
  if (!$('connect').hidden) {
    $('connect').disabled = false;
    $('token').focus();
  } else $('sso').focus();
}

async function api(path, change) {
  const response = await fetch(path, {
    method: change ? 'POST' : 'GET',
    cache: 'no-store',
    credentials: binding ? 'same-origin' : 'omit',
    redirect: 'error',
    headers: {
      ...(binding ? { 'X-Hub-Session': binding } : { Authorization: 'Bearer ' + token }),
      ...(change ? { 'Content-Type': 'application/json', 'Idempotency-Key': change.key } : {}),
    },
    body: change ? JSON.stringify(change.body) : undefined,
    signal: AbortSignal.timeout(15000),
  });
  const result = await response.json();
  if (!response.ok) {
    const error = new Error(result.error || 'Unable to complete the request.');
    error.status = response.status;
    throw error;
  }
  return result;
}

let revision = 0;
async function refresh(login = false) {
  const current = session;
  const version = ++revision;
  loading = true;
  try {
    const result = await api('/api/state');
    if (session !== current || version !== revision) return;
    if (
      state &&
      (state.tenant !== result.tenant || state.actor !== result.actor || state.role !== result.role)
    ) {
      disconnect();
      $('loginError').textContent = 'Your workspace changed. Connect again.';
      return;
    }
    if (!login && $('dialog').open && !sending) return;
    state = result;
    if (login) {
      $('welcome').hidden = true;
      $('console').hidden = false;
      navigate('dashboard');
    } else {
      if ($('feedback').textContent.startsWith('Refresh failed.')) notify('');
      const focused = document.activeElement;
      render();
      // Keep keyboard focus across automatic updates, without moving the viewport.
      if (!focused.isConnected && focused.matches('button[data-do]')) {
        const replacement = [...document.querySelectorAll('button[data-do]')].find(
          (button) => button.dataset.do === focused.dataset.do && button.dataset.id === focused.dataset.id,
        );
        (replacement || $('title')).focus({ preventScroll: true });
      }
    }
  } catch (error) {
    if (session !== current || version !== revision) return;
    if (login || [401, 403].includes(error.status)) {
      disconnect();
      $('loginError').textContent = error.status ? error.message : 'Cannot reach the Hub. Try again.';
    } else notify('Refresh failed. Displaying the last successful snapshot.', true);
  } finally {
    if (session === current && version === revision) loading = false;
  }
}

async function submit() {
  if (sending || !confirmation) return;
  const current = session;
  sending = true;
  for (const btn of $('dialog').querySelectorAll('button')) btn.disabled = true;
  try {
    const result = await api(confirmation.endpoint, confirmation);
    if (current !== session) return;
    confirmation = undefined;
    $('dialog').close();
    for (const btn of $('dialog').querySelectorAll('button')) btn.disabled = false;
    notify(
      'Action ' + result.type + ' · ' + result.status + '. See Approvals for its history.',
      result.status === 'failed',
    );
    await refresh();
  } catch (error) {
    if (current !== session) return;
    if (error.status === 401) {
      disconnect();
      $('loginError').textContent = 'Please connect again.';
    } else {
      $('dialogError').textContent = error.status
        ? error.message
        : 'No response. Retry with the same request key or close and refresh.';
    }
  } finally {
    if (current === session) sending = false;
    for (const btn of $('dialog').querySelectorAll('button')) btn.disabled = false;
  }
}

$('login').addEventListener('submit', (event) => {
  event.preventDefault();
  if ($('token').disabled || loading || !$('token').value.trim()) return;
  token = $('token').value.trim();
  $('token').value = '';
  $('loginError').textContent = '';
  $('connect').disabled = true;
  refresh(true);
});
$('dialog').addEventListener('cancel', (event) => {
  if (sending) event.preventDefault();
});
$('filters').addEventListener('input', ({ target }) => {
  if (target.id === 'search') query = target.value;
  if (target.id === 'status') status = target.value;
  if (target.id === 'route') route = target.value;
  page = 0;
  renderContent();
});
document.addEventListener('click', (event) => {
  const control = event.target.closest('button[data-do]');
  if (!control || !state) return;
  const { do: command, id } = control.dataset;
  switch (command) {
    case 'nav':
      return navigate(id);
    case 'metric':
      return navigate(id, { status: id === 'incidents' ? 'open' : id === 'actions' ? 'requested' : '' });
    case 'health':
      return navigate('integrations', { status: id });
    case 'route':
      return navigate('messages', { route: id });
    case 'issues':
      return navigate('incidents', { route: id });
    case 'affected': {
      const item = byId('incidents', id);
      if (!item.errorCode || !item.integrationId) return;
      return navigate('messages', {
        route: item.integrationId,
        exact: { field: 'errorCode', value: item.errorCode },
      });
    }
    case 'related':
      if (!id) return;
      return navigate('messages', { exact: { field: 'correlationId', value: id } });
    case 'clear-exact':
      return navigate(section, { status, query, route });
    case 'refresh':
      return refresh();
    case 'logout':
      return logout();
    case 'close':
      confirmation = undefined;
      return $('dialog').close();
    case 'reset':
      return navigate(section);
    case 'prev':
    case 'next':
      page += command === 'next' ? 1 : -1;
      renderContent();
      return window.scrollTo(0, 0);
    case 'integration':
      return integration(id);
    case 'message':
      return message(id);
    case 'incident':
      return incident(id);
    case 'action':
      return action(id);
    case 'submit':
      return submit();
    default:
      return confirm(command, id);
  }
});
setInterval(() => {
  if (
    state &&
    !sending &&
    !loading &&
    !$('dialog').open &&
    !document.hidden &&
    !document.activeElement.closest('input,select')
  )
    refresh();
}, 15000);
window.addEventListener('pagehide', disconnect);

async function logout() {
  const active = binding;
  disconnect();
  if (!active) return;
  $('sso').disabled = true;
  try {
    const response = await fetch('/auth/logout', {
      method: 'POST',
      headers: { 'X-Hub-Session': active },
      redirect: 'error',
      signal: AbortSignal.timeout(10000),
    });
    if (!response.ok) throw new Error();
  } catch {
    $('loginError').textContent =
      'Could not confirm sign-out. Clear site cookies before leaving this device.';
  } finally {
    $('sso').disabled = false;
  }
}

$('sso').addEventListener('click', () => location.assign('/auth/start'));
async function initialize() {
  const current = session;
  try {
    const response = await fetch('/api/session', { redirect: 'error', signal: AbortSignal.timeout(10000) });
    if (!response.ok) throw new Error();
    const info = await response.json();
    if (session !== current) return;
    if (info.sso === false) {
      for (const element of [
        $('token'),
        $('tokenHint'),
        $('connect'),
        document.querySelector('label[for="token"]'),
      ])
        element.hidden = false;
      $('token').disabled = $('connect').disabled = false;
      return;
    }
    $('sso').hidden = $('ssoHint').hidden = false;
    if (location.hash === '#sign-in-failed') {
      history.replaceState(null, '', '/');
      $('loginError').textContent = 'Sign-in failed. Check your workspace access or try again.';
    } else if (info.binding) {
      binding = info.binding;
      expiry = setTimeout(
        () => {
          disconnect();
          $('loginError').textContent = 'Session expired. Sign in again.';
        },
        info.expires * 1000 - Date.now(),
      );
      await refresh(true);
    }
  } catch {
    $('loginError').textContent = 'Cannot reach the Hub. Reload to try again.';
  }
}
initialize();
