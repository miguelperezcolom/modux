import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'node:https';
import { execFileSync } from 'node:child_process';
import { mkdtempSync, rmSync, readFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fixture, issuer } from './fixture.mjs';

const { chromium } = await import(process.env.HUB_PLAYWRIGHT || 'playwright-core');

test(
  'Chrome signs in with an ephemeral OIDC issuer, reloads and disconnects',
  { timeout: 30000 },
  async (t) => {
    const { replica, authorize } = await fixture(t);
    const dir = mkdtempSync(join(tmpdir(), 'hub-oidc-'));
    t.after(() => rmSync(dir, { recursive: true, force: true }));
    execFileSync(
      'openssl',
      [
        'req',
        '-x509',
        '-newkey',
        'rsa:2048',
        '-nodes',
        '-days',
        '1',
        '-keyout',
        'key.pem',
        '-out',
        'cert.pem',
        '-subj',
        '/CN=localhost',
      ],
      { cwd: dir, stdio: 'ignore' },
    );
    const tls = createServer({
      cert: readFileSync(join(dir, 'cert.pem')),
      key: readFileSync(join(dir, 'key.pem')),
    });
    await new Promise((resolve) => tls.listen(0, '127.0.0.1', resolve));
    t.after(() => tls.close());
    const publicOrigin = 'https://127.0.0.1:' + tls.address().port;
    const app = replica('operator', publicOrigin);
    tls.on('request', (req, res) => app.emit('request', req, res));
    const browser = await chromium.launch(
      process.env.CHROME ? { executablePath: process.env.CHROME } : { channel: 'chrome' },
    );
    t.after(() => browser.close());
    const page = await browser.newPage({ ignoreHTTPSErrors: true, viewport: { width: 390, height: 844 } });
    page.setDefaultTimeout(5000);
    await page.route(issuer + '/authorize**', (route) =>
      route.fulfill({
        status: 302,
        headers: { location: authorize(route.request().url()).href },
      }),
    );
    const click = (name) => page.getByRole('button', { name, exact: true }).click();
    // Session time comes from the server even when this device is an hour ahead.
    await page.addInitScript(() => {
      const clock = Date.now;
      Date.now = () => clock() + 3600000;
    });
    await page.goto(publicOrigin);
    await click('Sign in with SSO');
    await page.locator('.metrics').waitFor();
    assert.equal(page.url(), publicOrigin + '/');
    await page.reload();
    await page.locator('.metrics').waitFor();
    assert.equal(await page.locator('#identity small').textContent(), 'operator');
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true);
    assert.equal(await page.evaluate(() => document.cookie), '');
    await Promise.all([
      page.waitForResponse((res) => res.url() === publicOrigin + '/auth/logout' && res.status() === 204),
      click('Disconnect'),
    ]);
    await page.reload();
    await page.getByRole('button', { name: 'Sign in with SSO' }).waitFor();
    for (const selector of ['#token', 'label[for="token"]', '#tokenHint', '#connect'])
      assert.equal(await page.locator(selector).isVisible(), false);
    assert.equal(await page.locator('#ssoHint').isVisible(), true);
    assert.equal(await page.locator('#console').isVisible(), false);
  },
);
