// The public privacy page (/privacy): built from PRIVACY.md at build time, served with no cache, linked from More.
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import { privacyPage } from '../../privacy-page.mjs';

const root = join(__dirname, '..', '..', '..');
const read = (...p: string[]) => readFileSync(join(root, ...p), 'utf8');
const md = read('PRIVACY.md');
const events = JSON.parse(read('shared', 'rules', 'events.json')) as Record<string, unknown>;
const strings = JSON.parse(read('shared', 'rules', 'strings.en.json')) as Record<string, string>;
const hosting = JSON.parse(read('firebase.json')).hosting as {
  rewrites: Array<{ source: string; destination: string }>; headers: Array<{ source: string; headers: Array<{ key: string; value: string }> }>;
};
const names = Object.keys(events).filter((k) => !k.startsWith('$') && !k.startsWith('_'));

describe('the privacy page', () => {
  it('is built from PRIVACY.md and lists every event name and every heading', () => {
    const html = privacyPage(md, strings['app.name']!);
    expect(names.filter((n) => !html.includes(`<code>${n}</code>`))).toEqual([]);
    for (const h of md.match(/^## .*$/gm) ?? []) expect(html).toContain(`<h2>${h.slice(3).replace(/&/g, '&amp;')}</h2>`);
    expect(html).toContain('<title>Chalk Ticket privacy</title>');
  });

  it('the build writes it: vite.config.ts uses the privacy plugin on PRIVACY.md', () => {
    expect(read('web', 'vite.config.ts')).toMatch(/privacyPlugin\(\{[^}]*PRIVACY\.md/);
  });

  it('hosting serves /privacy before the app catch all, with no cache like "/"', () => {
    const at = hosting.rewrites.findIndex((r) => r.source === '/privacy' && r.destination === '/privacy.html');
    expect(at).toBeGreaterThanOrEqual(0);
    expect(at).toBeLessThan(hosting.rewrites.findIndex((r) => r.source === '**'));
    for (const src of ['/privacy', '/privacy.html']) {
      expect(hosting.headers.find((h) => h.source === src)?.headers).toContainEqual({ key: 'Cache-Control', value: 'no-cache' });
    }
  });

  it('has the one new shared key for the row', () => {
    expect(strings['more.privacy']).toBe('Privacy');
  });
});
