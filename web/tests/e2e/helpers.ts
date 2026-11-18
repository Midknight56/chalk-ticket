// Shared steps for the e2e specs.
import { expect, type Page } from '@playwright/test';

/** A new shop's first run: skip the tour, pick cm, start, close the model sheet, land on the empty queue. */
export async function firstRun(page: Page) {
  await page.goto('/');
  await page.getByRole('button', { name: 'Skip' }).click();
  await page.getByRole('button', { name: 'cm', exact: true }).click();
  await page.getByRole('button', { name: 'Start' }).click();
  await page.getByRole('button', { name: 'Done' }).click();
  await expect(page.getByText('No tickets yet. Start with the garment on your table.')).toBeVisible();
}
