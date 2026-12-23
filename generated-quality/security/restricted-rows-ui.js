// Walks a generated app in a browser as one user and records every request its screens send to the
// server, with the answer: every menu entry (CRUDs, listings, grouped panels, dashboards, histories,
// drawn pages), the first rows' records, the create forms and the choices of their pickers.
// Prints one JSON line per request: {kind, key, url, request, body (the answer)}.
//
// Usage: node restricted-rows-ui.js BASE APP_PATH USER PASSWORD   (PLAYWRIGHT: where to require it from)
const {chromium} = require(process.env.PLAYWRIGHT || 'playwright');
const [, , base, appPath, user, pw] = process.argv;
const MARK = 'ZQXRESTRICTED7731';

(async () => {
  const browser = await chromium.launch();
  const page = await (await browser.newContext()).newPage();
  const records = [];
  const menuPaths = new Map();
  page.on('response', async r => {
    if (!/\/mateu\//.test(r.url()) || r.request().method() !== 'POST') return;
    let answer = '';
    try { answer = await r.text(); } catch (e) { return; }
    let req = {};
    try { req = JSON.parse(r.request().postData() || '{}'); } catch (e) { /* not JSON */ }
    for (const m of answer.matchAll(/"label":"([^"]*)","component":null,"path":"(\/[^"]*)"/g)) menuPaths.set(m[2], m[1]);
    records.push({kind: 'ui', key: [r.url().replace(base, ''), (req.serverSideType || '').split('.').pop(), req.actionId || '', req.route || ''].join(' '),
      url: r.url().replace(base, ''), request: r.request().postData(), body: answer});
  });
  const settle = ms => page.waitForTimeout(ms);
  const tryClick = async (locator, ms = 2500) => {
    try { await locator.first().click({timeout: 2500}); await settle(ms); return true; } catch (e) { return false; }
  };

  await page.goto(base + '/login');
  await page.fill('input[name=username]', user);
  await page.fill('input[name=password]', pw);
  await page.click('button[type=submit], input[type=submit]');
  await settle(1500);
  await page.goto(base + appPath);
  await settle(4000);

  const home = base + appPath;
  for (const [p, label] of [...menuPaths]) {
    // by its address; when the app loses the route on the way (one that starts like the app's own
    // path), through the menu, as a person would
    const reached = () => records.some(r => r.url.endsWith('/sync' + p));
    await page.goto(base + (appPath === '/' ? '' : appPath) + p);
    await settle(3500);
    if (!reached()) {
      await page.goto(home);
      await settle(2500);
      const entries = page.getByText(label, {exact: true});
      for (let i = (await entries.count()) - 1; i >= 0 && !reached(); i--) {
        try { await entries.nth(i).click({timeout: 2500}); await settle(3000); } catch (e) { /* not this one */ }
      }
    }
    const url = page.url();
    // a record: the first row that names something (restricted or not)
    if (await tryClick(page.getByText(MARK), 3000) || await tryClick(page.getByText(/^plain-/), 3000)) {
      await page.goto(url);
      await settle(2500);
    }
    // the choices of every picker on the page (use-case forms show theirs at once), then a create form's
    const openPickers = async () => {
      const pickers = page.locator('vaadin-combo-box, vaadin-multi-select-combo-box, [role=combobox]');
      const n = Math.min(await pickers.count(), 8);
      for (let i = 0; i < n; i++) {
        try {
          await pickers.nth(i).click({timeout: 2000});
          await page.keyboard.press('ArrowDown');
          await settle(1500);
          await page.keyboard.press('Escape');
        } catch (e) { /* not visible */ }
      }
    };
    await openPickers();
    if (await tryClick(page.getByRole('button', {name: /^(New|Nuevo|Nueva|Create|Crear|Add|Añadir|Alta)$/i}), 3000)) {
      await openPickers();
    }
  }
  for (const r of records) console.log(JSON.stringify(r));
  console.error(`${user}: ${menuPaths.size} menu entries, ${records.length} requests`);
  await Promise.race([browser.close(), new Promise(r => setTimeout(r, 5000))]);
  process.exit(0);
})().catch(e => { console.error('ERR', e.message); process.exit(1); });
setTimeout(() => { console.error('timeout'); process.exit(2); }, 15 * 60 * 1000);
