// Every platform's sync writes go through firebase/firestore.rules: the saved payloads in
// shared/fixtures/sync-payloads/ (web and Android written by their own tests on the PC, ios.json by the Mac) are
// replayed in order on the emulator as a signed in user, and every write must be allowed.
import { existsSync, readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { initializeTestEnvironment, type RulesTestEnvironment } from '@firebase/rules-unit-testing';
import * as F from 'firebase/firestore';
import { replaySyncPayloads, refusals, type FirestoreFns, type SyncPayloads } from '@kit/testing';

const RULES = resolve(import.meta.dirname, process.env.RULES_FILE ?? '../../../firebase/firestore.rules');
const dir = resolve(import.meta.dirname, '../../../shared/fixtures/sync-payloads');
const fns = F as unknown as FirestoreFns;
let env: RulesTestEnvironment;

beforeAll(async () => {
  env = await initializeTestEnvironment({ projectId: 'demo-chalk-ticket-sync', firestore: { rules: readFileSync(RULES, 'utf8') } });
});
afterAll(async () => { await env?.cleanup(); });

describe('sync payloads pass the real rules', () => {
  for (const platform of ['web', 'android', 'ios'] as const) {
    const file = resolve(dir, `${platform}.json`);
    it.skipIf(platform === 'ios' && !existsSync(file))(`${platform}: every saved write is allowed${platform === 'ios' ? ' (ios.json comes from the Mac)' : ''}`, async () => {
      const p: SyncPayloads = JSON.parse(readFileSync(file, 'utf8'));
      expect(p.app).toBe('chalk-ticket');
      expect(p.platform).toBe(platform);
      await env.clearFirestore();
      const uid = `${platform}-user`;
      const r = await replaySyncPayloads(p, { db: env.authenticatedContext(uid).firestore(), uid, fs: fns });
      expect(refusals(r)).toEqual([]);
      expect(r.length).toBe(p.writes.length);
    });
  }

  it('the old Android Delete my data, the shop marked after the deletion record, is refused (found 18 Nov)', async () => {
    const p: SyncPayloads = JSON.parse(readFileSync(resolve(dir, 'android.json'), 'utf8'));
    const marker = p.writes.findIndex((w) => w.kind === 'account-deletion');
    const mark = p.writes.findIndex((w) => w.kind === 'shop' && w.data?.deleting === true);
    expect(mark).toBe(marker - 1);
    // As CoreActs.deleteMyDataRaw before the fix: the deletion record, then the shop write with deleting = true.
    const w = [...p.writes];
    [w[mark], w[marker]] = [w[marker]!, w[mark]!];
    await env.clearFirestore();
    const r = await replaySyncPayloads({ ...p, writes: w }, { db: env.authenticatedContext('old-android').firestore(), uid: 'old-android', fs: fns });
    expect(r.filter((x) => !x.ok).map((x) => `${x.write.kind} ${x.write.op}`)).toEqual(['shop set']);
  });

  it('times sent as text are refused (the rules want timestamps)', async () => {
    const p: SyncPayloads = JSON.parse(readFileSync(resolve(dir, 'android.json'), 'utf8'));
    const text = (v: unknown) => (v && typeof v === 'object' && '$timestamp' in v ? (v as { $timestamp: string }).$timestamp : v);
    const old: SyncPayloads = { ...p, writes: p.writes.map((w) => ({ ...w, data: w.data && Object.fromEntries(Object.entries(w.data).map(([k, v]) => [k, text(v)])) })) };
    await env.clearFirestore();
    const r = await replaySyncPayloads(old, { db: env.authenticatedContext('text-times').firestore(), uid: 'text-times', fs: fns });
    expect(r.filter((x) => !x.ok).length).toBeGreaterThan(0);
    expect(r.find((x) => x.write.kind === 'shop')?.ok).toBe(false);
  });
});
