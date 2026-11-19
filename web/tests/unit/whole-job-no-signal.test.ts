// T-47: a whole job with no signal (new ticket, fitting with a line, confirm, approve). Every step saves on this
// device, the sync chip counts the writes that wait, nothing reaches the account, and every record lands once signal
// comes back. Firestore holds a write until the server has it, so the fake remote holds each write until released.
// The Android twin is WholeJobNoSignalTest.
import { describe, expect, it } from 'vitest';
import { createMemoryStore } from '@kit/index';
import { createRepo } from '../../src/data/repo';
import { createWork } from '../../src/data/work';
import { createSync, type Remote } from '../../src/data/sync';
import type { SyncChip } from '../../src/app/app';

const flush = () => new Promise((r) => setTimeout(r, 0));

describe('T-47 a whole job with no signal', () => {
  it('saves here, counts what waits, writes nothing to the account, and lands everything when signal returns', async () => {
    let k = 0;
    const repo = await createRepo(createMemoryStore());
    const work = createWork(repo, { now: () => new Date('2026-11-17T16:00:00.000Z'), pickNumber: () => (k++ * 7) % 31 });
    const account = new Map<string, unknown>();
    const held: (() => void)[] = [];
    let online = false;
    const remote: Remote = {
      async set(path, data) { if (!online) await new Promise<void>((res) => held.push(res)); account.set(path, data); },
      async remove(path) { if (!online) await new Promise<void>((res) => held.push(res)); account.delete(path); },
    };
    let chip = { kind: 'allSaved' } as SyncChip;
    const s = createSync(repo, remote, 'uid1', (c) => { chip = c; });
    await work.startShop({ unit: 'cm', currency: 'USD' });
    s.start();
    await flush();

    let tk = await work.newTicket({ garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false });
    let f = work.newFitting(tk, 'Take in waist 2 cm.');
    const c = f.review.clauses[0]!;
    f = work.putLine(f, { part: 'waist', op: 'take_in', side: 'none', amount: 2, unit: 'cm', basis: 'total', quoteStart: c.start, quoteEnd: c.end });
    await work.confirm(tk, f);
    tk = repo.ticket(tk.id)!;
    const v = await work.approve(tk, work.approvalDraft(tk), { agreed: true });
    await flush();

    // Saved here, nothing in the account, and the chip counts what waits.
    expect(repo.ticket(tk.id)?.currentVersionId).toBe(v.id);
    expect(account.size).toBe(0);
    expect(chip.kind).toBe('waiting');
    expect(chip.kind === 'waiting' && chip.n).toBeGreaterThan(0);

    // Signal comes back: the held writes finish and every later push goes straight through.
    online = true;
    for (let i = 0; i < 20 && (held.length || chip.kind !== 'allSaved'); i++) { held.splice(0).forEach((r) => r()); await flush(); }
    await s.pushAll();
    expect(chip.kind).toBe('allSaved');
    const base = 'shops/uid1';
    for (const path of [base, `${base}/tickets/${tk.id}`, `${base}/tickets/${tk.id}/fittings/${f.id}`, `${base}/tickets/${tk.id}/versions/${v.id}`]) {
      expect([...account.keys()], path).toContain(path);
    }
    expect((account.get(`${base}/tickets/${tk.id}`) as { currentVersionId?: string }).currentVersionId).toBe(v.id);
    s.stop();
  });
});
