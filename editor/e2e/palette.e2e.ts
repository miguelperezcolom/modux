import { afterAll, beforeAll, expect, it } from 'vitest';
import { Browsing } from './editor.js';

let browsing: Browsing;
beforeAll(async () => { browsing = await Browsing.start(); });
afterAll(async () => { await browsing?.stop(); });

it('keeps names readable when resized, including relations and long documentation labels', async () => {
  const { page, errors } = await browsing.open({ width: 1400, height: 849 });
  const panel = page.locator('archi-shell .palette');
  await panel.getByRole('button', { name: /All of ArchiMate/i }).click();
  expect(await panel.locator('.pitem').count()).toBeGreaterThan(100);
  const grip = panel.locator('.presize');
  for (const width of [236, 170, 390]) {
    const box = (await grip.boundingBox())!;
    await page.mouse.move(box.x + 4, box.y + 20);
    await page.mouse.down();
    await page.mouse.move(1400 - width, box.y + 20);
    await page.mouse.up();
    await expect.poll(async () => Math.abs((await panel.boundingBox())!.width - width)).toBeLessThan(6);
    expect(await panel.locator('.lbl').evaluateAll(labels => labels.filter(label =>
      label.scrollWidth > label.clientWidth + 1 || label.scrollHeight > label.clientHeight + 1 ||
      label.getBoundingClientRect().right > label.closest('.body')!.getBoundingClientRect().right
    ).map(label => label.textContent))).toEqual([]);
  }
  expect(errors).toEqual([]);
});

it('searches, navigates and arms tools without placing a node on Enter', async () => {
  const { page, errors } = await browsing.open({ width: 1200, height: 760 });
  const palette = page.locator('archi-shell .palette');
  const search = palette.getByRole('searchbox', { name: 'Search palette' });
  await search.fill('use case');
  await search.press('ArrowDown');
  await page.keyboard.press('ArrowDown');
  await page.keyboard.press('Enter');
  expect(await palette.locator('.pitem[aria-pressed=true]').innerText()).toMatch(/Use case step/i);
  await page.keyboard.press('Escape');
  expect(await search.inputValue()).toBe('');
  await search.fill('composition');
  await search.press('Enter');
  expect(await palette.locator('.pitem[aria-pressed=true]').innerText()).toMatch(/Composition/i);
  await search.fill('Aggregate');
  await search.press('Enter');
  expect(await palette.locator('.pitem[aria-pressed=true]').innerText()).toMatch(/Aggregate/i);
  expect(await page.locator('g[data-node-id]').count()).toBe(0);
  expect(errors).toEqual([]);
});

it('jumps to documentation, then returns to the build tools without changing selection', async () => {
  const { page, errors } = await browsing.open({ width: 1400, height: 849 });
  const panel = page.locator('archi-shell .palette');
  for (const [label, key] of [['Document', 'document'], ['Build', 'build'], ['Relations', 'rel']]) {
    await panel.locator('nav').getByRole('button', { name: label }).click();
    const heading = panel.locator('[data-section="' + key + '"]');
    expect(await heading.evaluate(el => {
      const area = el.closest('.body')!.getBoundingClientRect();
      const bounds = el.getBoundingClientRect();
      return bounds.top >= area.top - 1 && bounds.bottom < area.bottom;
    })).toBe(true);
    expect(await panel.locator('.pitem.on').innerText()).toBe('Select');
  }
  expect(errors).toEqual([]);
});
