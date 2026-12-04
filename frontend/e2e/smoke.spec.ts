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

  // The ranking panel resolves to either results or a clear message — not a
  // perpetual spinner. (Needs the backend running with Gi* data.)
  const ranking = page.locator('#ranking');
  await expect(ranking.getByRole('heading', { name: 'Classement' })).toBeVisible();
  await expect
    .poll(async () => (await ranking.locator('.rank-row, .error-text, .muted').count()) > 0, {
      timeout: 15_000,
    })
    .toBe(true);

  // Changing a control must not throw.
  await variableSelect.selectOption('n_injury');
  await page.waitForTimeout(500);

  expect(errors, `page errors: ${errors.join('; ')}`).toHaveLength(0);
});
