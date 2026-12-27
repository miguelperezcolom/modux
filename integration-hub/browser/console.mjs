// Run beside the Hub core with Node and an installed Chrome. Demo credentials never leave this process and its browser.
import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import { createServer } from 'node:net';
import { once } from 'node:events';
import { createInterface } from 'node:readline';
import { fileURLToPath } from 'node:url';
import { test } from 'node:test';

const { chromium } = await import(process.env.HUB_PLAYWRIGHT || 'playwright-core');

test('inspect, request and approve a retry in the temporary sandbox', { timeout: 60000 }, async (t) => {
  const probe = createServer();
  probe.listen(0, '127.0.0.1');
  await once(probe, 'listening');
  const port = probe.address().port;
  await new Promise((resolve) => probe.close(resolve));
  const child = spawn(
    process.execPath,
    [fileURLToPath(new URL('../server.mjs', import.meta.url)), '--demo'],
    {
      env: { ...process.env, HUB_PORT: String(port) },
      stdio: ['ignore', 'pipe', 'inherit'],
    },
  );
  t.after(() => child.kill());
  const roles = {};
  for await (const line of createInterface({ input: child.stdout })) {
    const credential = line.match(/^Temporary demo (\w+) token: (\S+)$/);
    if (credential) roles[credential[1]] = credential[2];
    if (line.includes('http://127.0.0.1:')) break;
  }
  assert.ok(roles.viewer && roles.operator && roles.approver);
  const browser = await chromium.launch(
    process.env.CHROME ? { executablePath: process.env.CHROME } : { channel: 'chrome' },
  );
  t.after(() => browser.close());
  const page = await browser.newPage({ viewport: { width: 1366, height: 900 } });
  page.setDefaultTimeout(4500);
  const errors = [];
  page.on('pageerror', (e) => errors.push(e.message));
  const requests = [];
  page.on('request', (req) => {
    if (req.method() === 'POST') requests.push([new URL(req.url()).pathname, req.postDataJSON()]);
  });
  const click = (name) => page.getByRole('button', { name, exact: true }).first().click();
  const connect = async (role) => {
    await page.locator('#token').fill(roles[role]);
    await click('Connect');
    await page.locator('.metrics').waitFor();
    assert.equal(await page.locator('#token').inputValue(), '');
  };
  const nav = (label) =>
    page
      .locator('nav')
      .getByRole('button', { name: new RegExp(label) })
      .click();
  const fits = async () =>
    assert.equal(
      await page.evaluate(
        () =>
          document.documentElement.scrollWidth <= innerWidth &&
          [...document.querySelectorAll('dialog[open],.list')].every(
            (el) => el.scrollWidth <= el.clientWidth + 1,
          ),
      ),
      true,
    );
  const screenshot = async (name) => {
    if (process.env.HUB_SCREENSHOTS)
      await page.screenshot({ path: process.env.HUB_SCREENSHOTS + '/' + name + '.png', fullPage: true });
  };
  await page.goto('http://127.0.0.1:' + port);
  await screenshot('connect');
  await page.locator('#token').fill('bad-demo-token');
  await click('Connect');
  await page.locator('#loginError:not(:empty)').waitFor();
  await connect('viewer');
  await fits();
  await screenshot('overview');
  await nav('Topology');
  await click('booking-pms');
  assert.equal(await page.locator('dialog .primary').count(), 0);
  await click('Close');
  await nav('Messages');
  await click('Next');
  await click('Previous');
  await page.getByLabel('Search').fill('noMatches');
  assert.equal(await page.locator('tbody tr').count(), 0);
  await click('Reset');
  await click('Disconnect');
  await connect('operator');
  await nav('Topology');
  await click('erp');
  assert.equal(await page.locator('dialog .primary').count(), 0);
  await click('Close');
  await nav('Incidents');
  await click('TIMEOUT');
  await click('Acknowledge');
  await click('Confirm acknowledge');
  await page.locator('tbody .acknowledged').waitFor();
  await click('TIMEOUT');
  await click('Matching attempts');
  await fits();
  await page.setViewportSize({ width: 375, height: 810 });
  await fits();
  await click('sendBooking');
  await click('Same correlation');
  assert.equal(await page.locator('tbody tr').count(), 1);
  await click('sendBooking');
  await fits();
  await screenshot('attempt');
  await click('Request retry');
  await click('Cancel');
  assert.equal(requests.length, 1);
  await click('sendBooking');
  await click('Request retry');
  await click('Confirm retry');
  await page.locator('#feedback').filter({ hasText: 'requested' }).waitFor();
  // A queued retry must not hide an emergency pause.
  await nav('Topology');
  await click('booking-pms');
  await click('Request pause');
  await click('Cancel');
  await nav('Approvals');
  await click('retry');
  assert.equal(await page.locator('dialog [data-do="approve"]').count(), 0);
  await click('Close');
  await click('Disconnect');
  await connect('approver');
  await fits();
  await screenshot('mobile');
  await nav('Approvals');
  await fits();
  await click('retry');
  await click('Approve');
  await click('Confirm approve');
  await page.locator('#feedback').filter({ hasText: 'approved' }).waitFor();
  await page.setViewportSize({ width: 980, height: 850 });
  for (let i = 0; i < 15; i++) {
    await click('Refresh');
    if (await page.locator('tr').filter({ hasText: 'retry' }).locator('.completed').count()) break;
    await new Promise((resolve) => setTimeout(resolve, 200));
  }
  await page.locator('tr').filter({ hasText: 'retry' }).locator('.completed').waitFor();
  await fits();
  await click('retry');
  await page.locator('dialog .running').waitFor();
  await click('Latest attempt');
  await page.locator('dialog .delivered').waitFor();
  await click('Close');
  await nav('Messages');
  await fits();
  await nav('Overview');
  await fits();
  const requestControl = async (type, decision) => {
    await click('Disconnect');
    await connect('operator');
    await nav('Topology');
    await click('crm');
    await click('Request ' + type);
    await click('Confirm ' + type);
    await page.locator('#feedback').filter({ hasText: 'requested' }).waitFor();
    await click('Disconnect');
    await connect('approver');
    await nav('Approvals');
    await page
      .locator('tr')
      .filter({ hasText: type })
      .filter({ hasText: 'requested' })
      .getByRole('button')
      .click();
    await click(decision);
    await click('Confirm ' + decision.toLowerCase());
    await page
      .locator('#feedback')
      .filter({ hasText: decision === 'Approve' ? 'approved' : 'rejected' })
      .waitFor();
    if (decision === 'Approve') {
      const completed = page.locator('tr').filter({ hasText: type }).locator('.completed');
      for (let i = 0; i < 15 && !(await completed.count()); i++) {
        await new Promise((resolve) => setTimeout(resolve, 200));
        await click('Refresh');
      }
      await completed.waitFor();
    }
  };
  await requestControl('pause', 'Reject');
  await requestControl('pause', 'Approve');
  await requestControl('resume', 'Approve');
  await page.reload();
  await page.locator('#token').waitFor();
  assert.equal(await page.evaluate(() => localStorage.length + sessionStorage.length), 0);
  assert.deepEqual(
    requests.map(([, body]) => body.type),
    ['acknowledge', 'retry', undefined, 'pause', undefined, 'pause', undefined, 'resume', undefined],
  );
  assert.match(requests[2][0], /\/approve$/);
  // A deliberately incomplete snapshot tests display fallbacks outside the core's normal contract.
  await page.route('**/api/state', async (route) => {
    const response = await route.fetch();
    const snapshot = await response.json();
    const marker = '<b data-non-numeric>not a metric</b>';
    Object.assign(snapshot.integrations[0], { p95Ms: null, pending: marker, errorRate: null });
    delete snapshot.integrations[1].p95Ms;
    const original = snapshot.messages[0];
    const sample = { ...original, integrationId: 'booking-pms', status: 'failed' };
    snapshot.messages = [
      { ...sample, id: 'a', operation: 'first', correlationId: 'corr-1', errorCode: 'TIMEOUT' },
      { ...sample, id: 'b', operation: 'suffix', correlationId: 'corr-10', errorCode: 'TIMEOUT_EXTRA' },
      {
        ...sample,
        id: 'c',
        operation: 'TIMEOUT',
        correlationId: '',
        traceId: 'corr-1',
        errorCode: '',
        status: 'delivered',
        attempt: marker,
        durationMs: null,
      },
      {
        ...sample,
        id: 'd',
        operation: 'other',
        integrationId: 'crm',
        correlationId: 'corr-1',
        errorCode: 'TIMEOUT',
      },
    ];
    const incident = { ...snapshot.incidents[0], integrationId: 'booking-pms' };
    snapshot.incidents = [
      { ...incident, id: 'caseA', errorCode: 'TIMEOUT' },
      { ...incident, id: 'caseB', errorCode: '' },
    ];
    await route.fulfill({ json: snapshot });
  });
  await connect('viewer');
  assert.equal(await page.locator('.metrics b').nth(1).innerText(), '—');
  assert.equal(await page.locator('[data-non-numeric]').count(), 0);
  await nav('Messages');
  assert.equal(await page.locator('[data-non-numeric]').count(), 0);
  assert.equal(await page.locator('td[data-label="Attempt"]').nth(2).innerText(), '—');
  await click('TIMEOUT');
  assert.equal(await page.locator('dialog [data-do="related"]').count(), 0);
  await click('Close');
  await click('first');
  await click('Same correlation');
  const operations = () => page.locator('tbody [data-do="message"]').allTextContents();
  assert.deepEqual(await operations(), ['first', 'other']);
  await page.getByLabel('Integration').selectOption('crm');
  assert.deepEqual(await operations(), ['other']);
  await click('Correlation ID: corr-1 ×');
  assert.equal(await page.getByLabel('Integration').inputValue(), 'crm');
  await nav('Incidents');
  await click('Unknown');
  assert.equal(await page.locator('dialog [data-do="affected"]').count(), 0);
  await click('Close');
  await click('TIMEOUT');
  await click('Matching attempts');
  assert.deepEqual(await operations(), ['first']);
  await click('Reset');
  assert.equal((await operations()).length, 4);
  assert.deepEqual(errors, []);
});
