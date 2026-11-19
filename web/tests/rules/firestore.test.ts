// Rules tests on the Firestore emulator (spec 4i, 16.A10, 16.A17; tests T-21 and the rule rows of 16.A17).
// Run: npm run test:rules (starts the emulator for project demo-chalk-ticket).
// RULES_FILE may point at another rules file; the "open" file shows each refusal test failing first.
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { afterAll, beforeAll, beforeEach, describe, it } from 'vitest';
import {
  assertFails, assertSucceeds, initializeTestEnvironment, type RulesTestEnvironment,
} from '@firebase/rules-unit-testing';
import { Timestamp, deleteDoc, doc, getDoc, increment, setDoc, updateDoc, type Firestore } from 'firebase/firestore';

const RULES = resolve(import.meta.dirname, process.env.RULES_FILE ?? '../../../firebase/firestore.rules');
const A = 'alice', B = 'bob';
const ID = (n: number) => `01JD${String(n).padStart(22, '0')}`;
const now = Timestamp.fromMillis(Date.UTC(2026, 10, 17, 21, 0, 0));

let env: RulesTestEnvironment;
const db = (uid: string | null): Firestore =>
  (uid ? env.authenticatedContext(uid) : env.unauthenticatedContext()).firestore() as unknown as Firestore;

const shop = (over: Record<string, unknown> = {}) => ({
  schemaVersion: 1, shopId: ID(1), shopName: 'Seam Room', unit: 'cm', currency: 'USD', taxPct: 8, rushPct: 25,
  deviceOnly: false, secondReader: true, shareUsage: false, printName: true, deleting: false,
  createdAt: now, updatedAt: now, ...over,
});
const ticket = (over: Record<string, unknown> = {}) => ({
  schemaVersion: 1, id: ID(10), number: 'K7M2', garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24',
  rush: false, state: 'draft', fittingCount: 0, currentVersion: 0, approvedFittingSeq: 0, stale: false, openPins: 0,
  remarks: [], allowances: [], cutChoices: [], createdOn: 'web', createdAt: now, updatedAt: now, ...over,
});
const fitting = (over: Record<string, unknown> = {}) => ({
  schemaVersion: 1, id: ID(20), seq: 1, noteText: 'shorten hem 2 cm', readBy: 'device', status: 'draft',
  lines: [], remarks: [], dropped: [], removedKeys: [], asymOk: [], secondReader: { status: 'off' },
  review: { noteDigest: 'a'.repeat(64), clauses: [] }, createdOn: 'web', createdAt: now, updatedAt: now, ...over,
});
const version = (over: Record<string, unknown> = {}) => ({
  schemaVersion: 1, id: ID(30), n: 1, fittingId: ID(20), fittingSeq: 1, lines: [], remarks: [], currency: 'USD',
  taxPct: 8, rushPct: 25, subtotalMinor: 2000, rushMinor: 0, taxMinor: 160, totalMinor: 2160, secondReader: 'off',
  code: 'A1F3', ticketSnapshot: { number: 'K7M2', garment: 'trousers', label: 'Navy suit', dueDate: '2026-11-24', rush: false, shopName: 'Seam Room' },
  approvalDigest: 'b'.repeat(64), approvedAt: now, approvedOn: 'web', ...over,
});
const job = (over: Record<string, unknown> = {}) => ({
  id: ID(40), kind: 'read_note', feature: 'read', status: 'waiting', attempts: 0, modelIndex: 0, quotaHits: 0,
  nextTryAt: null, claimedBy: null, claimUntil: null, deviceId: ID(2), payload: { chunk: 'shorten hem 2 cm' },
  payloadRef: null, bytes: 16, lastError: null, result: null, createdAt: 1763413200000, updatedAt: 1763413200000, ...over,
});
const priceRow = (over: Record<string, unknown> = {}) => ({
  schemaVersion: 1, id: ID(50), label: 'Hem trousers', garment: 'trousers', part: 'leg_hem', op: 'shorten',
  priceMinor: 2000, currency: 'USD', chargeScope: 'both', origin: 'manual', createdAt: now, updatedAt: now, ...over,
});

const tPath = (uid = A) => `shops/${uid}/tickets/${ID(10)}`;

beforeAll(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-chalk-ticket',
    firestore: { rules: readFileSync(RULES, 'utf8'), host: '127.0.0.1', port: Number(process.env.FIRESTORE_EMULATOR_HOST?.split(':')[1] ?? 8083) },
  });
});
afterAll(async () => { await env?.cleanup(); });
beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const f = ctx.firestore() as unknown as Firestore;
    await setDoc(doc(f, `shops/${A}`), shop());
  });
});

describe('owner isolation', () => {
  it('the owner reads and writes their shop', async () => {
    await assertSucceeds(getDoc(doc(db(A), `shops/${A}`)));
    await assertSucceeds(setDoc(doc(db(A), `shops/${A}`), shop({ shopName: 'Hem Corner' })));
  });
  it('another user cannot read the shop', async () => { await assertFails(getDoc(doc(db(B), `shops/${A}`))); });
  it('another user cannot write a ticket in the shop', async () => { await assertFails(setDoc(doc(db(B), tPath()), ticket())); });
  it('no sign in, no read', async () => { await assertFails(getDoc(doc(db(null), `shops/${A}`))); });
  it('no other path is open', async () => { await assertFails(setDoc(doc(db(A), `notes/${A}`), { a: 1 })); });
});

describe('outer shapes (T-21 and size limits)', () => {
  it('a good ticket is written', async () => { await assertSucceeds(setDoc(doc(db(A), tPath()), ticket())); });
  it('T-21: a top level name field is refused', async () => { await assertFails(setDoc(doc(db(A), tPath()), ticket({ customerName: 'Ana' }))); });
  it('T-21: a phone field on the shop is refused', async () => { await assertFails(setDoc(doc(db(A), `shops/${A}`), shop({ phone: '555' }))); });
  it('the document id must equal the record id', async () => { await assertFails(setDoc(doc(db(A), `shops/${A}/tickets/${ID(11)}`), ticket())); });
  it('a non ULID id is refused', async () => {
    await assertFails(setDoc(doc(db(A), `shops/${A}/tickets/ticket-1`), ticket({ id: 'ticket-1' })));
  });
  it('a note over 2,000 characters is refused', async () => {
    await assertFails(setDoc(doc(db(A), `${tPath()}/fittings/${ID(20)}`), fitting({ noteText: 'x'.repeat(2001) })));
  });
  it('a business date as a timestamp is refused', async () => { await assertFails(setDoc(doc(db(A), tPath()), ticket({ dueDate: now }))); });
  it('a JSON string time is refused', async () => {
    await assertFails(setDoc(doc(db(A), tPath()), ticket({ createdAt: '2026-11-17T21:00:00.000Z' })));
  });
  it('a price row needs its currency and charge scope', async () => {
    await assertSucceeds(setDoc(doc(db(A), `shops/${A}/priceRows/${ID(50)}`), priceRow()));
    const { chargeScope: _c, ...noScope } = priceRow();
    await assertFails(setDoc(doc(db(A), `shops/${A}/priceRows/${ID(51)}`), { ...noScope, id: ID(51) }));
  });
  it('a ticket id and created time never change', async () => {
    await assertSucceeds(setDoc(doc(db(A), tPath()), ticket()));
    await assertFails(updateDoc(doc(db(A), tPath()), { createdAt: Timestamp.fromMillis(0) }));
    await assertSucceeds(updateDoc(doc(db(A), tPath()), { label: 'Grey suit', updatedAt: now }));
  });
});

describe('parent shop and deletion (16.A10, 16.A17)', () => {
  it('a ticket needs its parent shop', async () => { await assertFails(setDoc(doc(db(B), tPath(B)), ticket())); });
  it('no business write while the shop is deleting', async () => {
    await assertSucceeds(updateDoc(doc(db(A), `shops/${A}`), { deleting: true, updatedAt: now }));
    await assertFails(setDoc(doc(db(A), tPath()), ticket()));
  });
  it('a deleting shop never goes back', async () => {
    await assertSucceeds(updateDoc(doc(db(A), `shops/${A}`), { deleting: true, updatedAt: now }));
    await assertFails(updateDoc(doc(db(A), `shops/${A}`), { deleting: false, updatedAt: now }));
  });
  it('the owner can still delete during deletion', async () => {
    await assertSucceeds(setDoc(doc(db(A), tPath()), ticket()));
    await assertSucceeds(updateDoc(doc(db(A), `shops/${A}`), { deleting: true, updatedAt: now }));
    await assertSucceeds(deleteDoc(doc(db(A), tPath())));
    await assertSucceeds(deleteDoc(doc(db(A), `shops/${A}`)));
  });
  it('the marker goes from deleting to deleted, never back, never removed', async () => {
    const m = doc(db(A), `accountDeletions/${A}`);
    await assertSucceeds(setDoc(m, { schemaVersion: 1, state: 'deleting', startedAt: now }));
    await assertFails(setDoc(m, { schemaVersion: 1, state: 'deleted', startedAt: Timestamp.fromMillis(0), finishedAt: now }));
    await assertSucceeds(setDoc(m, { schemaVersion: 1, state: 'deleted', startedAt: now, finishedAt: now }));
    await assertFails(setDoc(m, { schemaVersion: 1, state: 'deleting', startedAt: now }));
    await assertFails(deleteDoc(m));
  });
  it('another user cannot read or make the marker', async () => {
    await assertFails(setDoc(doc(db(B), `accountDeletions/${A}`), { schemaVersion: 1, state: 'deleting', startedAt: now }));
    await assertFails(getDoc(doc(db(B), `accountDeletions/${A}`)));
  });
  it('with a marker, an old session cannot recreate the shop or a ticket', async () => {
    await assertSucceeds(setDoc(doc(db(A), `accountDeletions/${A}`), { schemaVersion: 1, state: 'deleting', startedAt: now }));
    await assertFails(setDoc(doc(db(A), `shops/${A}`), shop()));
    await assertFails(setDoc(doc(db(A), tPath()), ticket()));
  });
});

describe('records that never change', () => {
  beforeEach(async () => { await assertSucceeds(setDoc(doc(db(A), tPath()), ticket())); });
  it('a version is created, never updated, and may be deleted', async () => {
    const v = doc(db(A), `${tPath()}/versions/${ID(30)}`);
    await assertSucceeds(setDoc(v, version()));
    await assertFails(updateDoc(v, { totalMinor: 1 }));
    await assertSucceeds(deleteDoc(v));
  });
  it('a version needs its ticket snapshot and approval digest', async () => {
    await assertFails(setDoc(doc(db(A), `${tPath()}/versions/${ID(31)}`), version({ id: ID(31), approvalDigest: 'short' })));
  });
  it('a confirmed fitting never changes; a draft does', async () => {
    const f = doc(db(A), `${tPath()}/fittings/${ID(20)}`);
    await assertSucceeds(setDoc(f, fitting()));
    await assertSucceeds(updateDoc(f, { noteText: 'shorten hem 3 cm', updatedAt: now }));
    await assertSucceeds(updateDoc(f, { status: 'confirmed', confirmedAt: now, updatedAt: now }));
    await assertFails(updateDoc(f, { noteText: 'shorten hem 9 cm', updatedAt: now }));
  });
  it('the second reader may update a confirmed fitting, but only secondReader and updatedAt', async () => {
    const f = doc(db(A), `${tPath()}/fittings/${ID(22)}`);
    await assertSucceeds(setDoc(f, fitting({ id: ID(22), status: 'confirmed', confirmedAt: now, secondReader: { status: 'waiting', diffs: [] } })));
    await assertSucceeds(updateDoc(f, { secondReader: { status: 'agreed', model: 'gemini-4-hydrogen', at: now, diffs: [], sameModel: false }, updatedAt: now }));
    await assertSucceeds(updateDoc(f, { secondReader: { status: 'differs', model: 'gemini-4-hydrogen', at: now, diffs: [{ k: 1 }], kept: ['mine'] }, updatedAt: now }));
    await assertFails(updateDoc(f, { secondReader: { status: 'agreed', diffs: [] }, noteText: 'shorten hem 9 cm', updatedAt: now }));
    await assertFails(updateDoc(f, { secondReader: { status: 'maybe', diffs: [] }, updatedAt: now }));
    await assertFails(updateDoc(f, { secondReader: { status: 'agreed', diffs: [], extra: 1 }, updatedAt: now }));
  });
  it('R40: a fitting whose answer reported no side (readBy unknown) is written, draft and confirmed', async () => {
    await assertSucceeds(setDoc(doc(db(A), `${tPath()}/fittings/${ID(23)}`), fitting({ id: ID(23), readBy: 'unknown' })));
    await assertSucceeds(setDoc(doc(db(A), `${tPath()}/fittings/${ID(24)}`), fitting({ id: ID(24), readBy: 'unknown', status: 'confirmed', confirmedAt: now })));
  });
  it('a readBy outside the six words is refused', async () => {
    await assertFails(setDoc(doc(db(A), `${tPath()}/fittings/${ID(25)}`), fitting({ id: ID(25), readBy: 'phone' })));
  });
  it('a confirmed fitting needs its confirmed time', async () => {
    await assertFails(setDoc(doc(db(A), `${tPath()}/fittings/${ID(21)}`), fitting({ id: ID(21), status: 'confirmed' })));
  });
});

describe('kit records', () => {
  it('a kit job is written and claimed', async () => {
    const j = doc(db(A), `shops/${A}/jobs/${ID(40)}`);
    await assertSucceeds(setDoc(j, job()));
    await assertSucceeds(updateDoc(j, { status: 'running', claimedBy: ID(2), claimUntil: 1763413260000, updatedAt: 1763413201000 }));
  });
  it('a job keeps the Send yes as a bool (kit 882ee5a), and nothing else', async () => {
    await assertSucceeds(setDoc(doc(db(A), `shops/${A}/jobs/${ID(42)}`), job({ id: ID(42), approved: true })));
    await assertFails(setDoc(doc(db(A), `shops/${A}/jobs/${ID(43)}`), job({ id: ID(43), approved: 'yes' })));
  });
  it('a job of an unknown kind is refused', async () => {
    await assertFails(setDoc(doc(db(A), `shops/${A}/jobs/${ID(41)}`), job({ id: ID(41), kind: 'chat' })));
  });
  it('a job cannot change its kind', async () => {
    const j = doc(db(A), `shops/${A}/jobs/${ID(40)}`);
    await assertSucceeds(setDoc(j, job()));
    await assertFails(updateDoc(j, { kind: 'price_list' }));
  });
  it('a run row is create only and holds no text', async () => {
    const r = doc(db(A), `shops/${A}/aiRuns/run1`);
    const row = { id: 'run1', feature: 'read', source: 'device', ok: true, modelName: null, ms: 900, bytesUp: 0, at: 1763413200000 };
    await assertSucceeds(setDoc(r, row));
    await assertFails(updateDoc(r, { ok: false }));
    await assertFails(setDoc(doc(db(A), `shops/${A}/aiRuns/run2`), { ...row, id: 'run2', prompt: 'shorten hem' }));
  });
  it('usage is per month and only the 7 character month id', async () => {
    await assertSucceeds(setDoc(doc(db(A), `shops/${A}/usage/2026-11`), { schemaVersion: 1, month: '2026-11', platform: 'web', counts: {} }));
    await assertFails(setDoc(doc(db(A), `shops/${A}/usage/2026-1x`), { schemaVersion: 1, month: '2026-1x', platform: 'web', counts: {} }));
  });
  it('usage counts hold only the 48 names, each a whole number; the app merge with increment passes', async () => {
    const u = doc(db(A), `shops/${A}/usage/2026-11`);
    const base = { schemaVersion: 1, month: '2026-11', platform: 'web' };
    await assertSucceeds(setDoc(u, { ...base, counts: { tour_start: increment(1), pin_shown: increment(3) } }, { merge: true }));
    await assertSucceeds(setDoc(u, { ...base, counts: { pin_shown: increment(2) } }, { merge: true }));
    await assertFails(setDoc(u, { ...base, counts: { 'Avery Stone': increment(1) } }, { merge: true }));
    await assertFails(setDoc(u, { ...base, counts: { tour_start: 'Avery Stone' } }, { merge: true }));
    await assertFails(setDoc(u, { ...base, counts: { tour_start: 1.5 } }, { merge: true }));
  });
});
