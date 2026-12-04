import { expect, test } from '@playwright/test';

/**
 * Smoke test: the app boots, renders its shell, talks to the backend through
 * the dev proxy, and either shows ranked hotspots or a graceful error — it
 * never shows a blank screen or an unhandled exception.
 */
test('loads the hotspots map shell and the hotspot layer', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (e) => errors.push(e.message));

  await page.goto('/');

  // Shell.
  await expect(page).toHaveTitle(/CityPulse/);
  await expect(page.locator('.brand')).toHaveText('CityPulse');

  // Controls with the expected closed sets.
  const windowSelect = page.locator('#window-select');
  const variableSelect = page.locator('#variable-select');
  await expect(windowSelect).toBeVisible();
  await expect(variableSelect).toBeVisible();
  await expect(windowSelect.locator('option')).toHaveCount(5);
  await expect(variableSelect.locator('option')).toHaveCount(4);

  // MapLibre canvas mounted.
  await expect(page.locator('#map canvas')).toBeVisible();

  // The window control shows the backend-resolved date range (from /windows).
  const rangeCaption = page.locator('#window-range');
  await expect(rangeCaption).not.toHaveText('');
  await expect(rangeCaption).not.toHaveText('plage indisponible');

  // The map layers actually received cells and clusters (default last36m/n_fatal).
  const readCounts = () =>
    page.evaluate(
      () =>
        (
          globalThis as typeof globalThis & {
            __cityPulse?: { hotspots: number; rankingCells: number; clusters: number };
          }
        ).__cityPulse,
    );
  await expect
    .poll(async () => (await readCounts())?.hotspots ?? 0, { timeout: 15_000 })
    .toBeGreaterThan(0);
  const loaded = await readCounts();
  // The map draws the FULL Gi* family from /gistar/layer, not the 500-capped
  // /gistar ranking — so the layer must hold well over 500 cells on real data.
  expect(loaded?.hotspots, 'full family rendered (layer > 500 cells)').toBeGreaterThan(500);
  // The ranking list stays fed from /gistar and is therefore capped at 500.
  expect(loaded?.rankingCells, 'ranking cells capped').toBeLessThanOrEqual(500);
  expect(loaded?.clusters, 'clusters rendered').toBeGreaterThan(0);

  // The ranking panel resolves to actual rows (not a perpetual spinner).
  const ranking = page.locator('#ranking');
  await expect(ranking.getByRole('heading', { name: 'Classement' })).toBeVisible();
  await expect(ranking.locator('.rank-row').first()).toBeVisible({ timeout: 15_000 });

  // Changing a control must not throw.
  await variableSelect.selectOption('n_injury');
  await page.waitForTimeout(500);

  expect(errors, `page errors: ${errors.join('; ')}`).toHaveLength(0);
});

test('clicking a hotspot cell opens the detail panel and draws its crashes', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (e) => errors.push(e.message));

  await page.goto('/');

  // Wait for the ranking to have rows (the family loaded).
  const firstRank = page.locator('#ranking .rank-row').first();
  await expect(firstRank).toBeVisible({ timeout: 15_000 });

  // Clicking a ranked (hotspot) cell flies to it and opens the panel.
  await firstRank.click();

  const panel = page.locator('#panel');
  await expect(panel).toBeVisible();
  await expect(panel.locator('.panel-header')).toBeVisible();

  // The panel resolves to a cell detail (test seam set once showCell finishes).
  await expect
    .poll(
      async () =>
        page.evaluate(
          () =>
            (
              globalThis as typeof globalThis & {
                __cityPulseCell?: { cellId: string; crashesTotal: number; crashesDrawn: number };
              }
            ).__cityPulseCell,
        ),
      { timeout: 15_000 },
    )
    .not.toBeUndefined();

  const cell = await page.evaluate(
    () =>
      (
        globalThis as typeof globalThis & {
          __cityPulseCell?: { cellId: string; crashesTotal: number; crashesDrawn: number };
        }
      ).__cityPulseCell,
  );

  // On real data a top hotspot cell has located crashes; the points layer must
  // then have received features and the panel shows the key-figures section.
  if ((cell?.crashesTotal ?? 0) > 0) {
    expect(cell?.crashesDrawn ?? 0).toBeGreaterThan(0);
    await expect(panel.getByRole('heading', { name: 'Chiffres clés' })).toBeVisible();
  }

  // Esc closes the panel again.
  await page.keyboard.press('Escape');
  await expect(panel).toBeHidden();

  expect(errors, `page errors: ${errors.join('; ')}`).toHaveLength(0);
});
