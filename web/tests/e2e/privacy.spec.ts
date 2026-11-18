// More has a Privacy row that opens the policy page (/privacy, built from PRIVACY.md), with every event name.
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { expect, test } from '@playwright/test';
import { firstRun } from './helpers';

test('More has a Privacy row that opens the policy page, with every event name, no sign in', async ({ page, context }) => {
  await firstRun(page);
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'More', exact: true }).click();
  const [policy] = await Promise.all([context.waitForEvent('page'), page.getByRole('link', { name: 'Privacy', exact: true }).click()]);
  await policy.waitForLoadState();
  expect(new URL(policy.url()).pathname).toBe('/privacy');
  await expect(policy.getByRole('heading', { level: 1, name: 'Privacy' })).toBeVisible();
  const html = await policy.content();
  const events = JSON.parse(readFileSync(join(import.meta.dirname, '..', '..', '..', 'shared', 'rules', 'events.json'), 'utf8')) as Record<string, unknown>;
  expect(Object.keys(events).filter((n) => !n.startsWith('$') && !n.startsWith('_') && !html.includes(`<code>${n}</code>`))).toEqual([]);
});
