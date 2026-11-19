// R-46 on web (spec C: "App restart with network off after full preparation. Fonts, rules, drawings, templates and
// required ticket history available locally."), as Android ui/OfflineRestartTest.kt. After a shop is set up and a
// ticket approved, the app starts again with no network:
// - the fonts come from packages in the build (@fontsource), never a web address;
// - rules, prompts, schemas, drawings and the ticket page are bundled by import; the app fetches no file at run time;
// - the ticket page links nothing on the web, so it prints offline;
// - the tickets, versions and fittings are all there, and the approved ticket's page fills.
// tools/offline-check.mjs proves the same build reloads from the service worker with no signal, in a real browser.
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
import { cleanup } from '@testing-library/preact';
import { createMemoryStore } from '@kit/index';
import tpl from '@shared/ticket-template/ticket.html?raw';
import { boot } from './helpers';
import { seed } from '../../src/dev/seed';
import { ticketHtml } from '../../src/print/ticketPrint';

const web = resolve(import.meta.dirname, '../..');
const WEB = ['http://', 'https://', '//fonts.', 'url(//'];
const files = (dir: string): string[] => readdirSync(dir).flatMap((f) => {
  const p = join(dir, f);
  return statSync(p).isDirectory() ? files(p) : [p];
});

describe('R-46 a restart with no network has everything the shop needs', { timeout: 20_000 }, () => {
  it('fonts are packed, and no app file or ticket page reaches the web', () => {
    const css = files(join(web, 'src')).filter((p) => p.endsWith('.css')).map((p) => readFileSync(p, 'utf8')).join('\n');
    const imports = [...css.matchAll(/@import\s+['"]([^'"]+)['"]/g)].map((m) => m[1]!);
    expect(imports.length).toBeGreaterThan(0);
    for (const i of imports) expect(i.startsWith('@fontsource/'), i).toBe(true);
    for (const w of WEB) expect(css.includes(w), `css links ${w}`).toBe(false);
    for (const p of files(join(web, 'src')).filter((x) => /\.tsx?$/.test(x))) {
      const s = readFileSync(p, 'utf8');
      expect(/\bfetch\(\s*['"`]https?:/.test(s), `${p} fetches a web file`).toBe(false);
      expect(/\bfetch\([^)]*shared\//.test(s), `${p} fetches a shared file at run time`).toBe(false);
    }
    for (const w of [...WEB, '@import', '<link']) expect(tpl.includes(w), `the ticket page has ${w}`).toBe(false);
  });

  it('after a restart with no network, every ticket is there and the ticket page fills', async () => {
    const kv = createMemoryStore();
    let s!: Awaited<ReturnType<typeof seed>>;
    const b1 = await boot('/queue', async (work, repo) => { s = await seed({ work, repo }); }, { kv });
    const id = s.approved.id;
    const tickets = b1.repo.tickets().map((t) => t.id).sort();
    const versions = JSON.stringify(b1.repo.versions(id));
    const fittings = JSON.stringify(b1.repo.fittings(id));

    cleanup(); // the page dies; it starts again with no network
    const b2 = await boot('/queue', undefined, { kv, shop: false, online: false });
    expect(b2.app.online.value).toBe(false);
    expect(b2.repo.tickets().map((t) => t.id).sort()).toEqual(tickets);
    expect(JSON.stringify(b2.repo.versions(id))).toBe(versions);
    expect(JSON.stringify(b2.repo.fittings(id))).toBe(fittings);
    const tk = b2.repo.ticket(id)!;
    const v = b2.repo.versions(id).find((x) => x.id === tk.currentVersionId)!;
    const page = ticketHtml(b2.app, tk, v, { includeName: false, checked: v.approvedAt });
    expect(page).toContain(v.ticketSnapshot.number);
    for (const w of WEB) expect(page.includes(w), `the filled page links ${w}`).toBe(false);
  });
});
