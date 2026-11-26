// A cloud model call waits for the Firebase sign in when there is signal. AI Logic refuses a call with no signed in
// user (HTTP 401 "Request is missing required authentication credential", seen on Highwater's judges preview on
// 17 Nov when a read left before the anonymous sign up finished). Two sign ups at once would make two users, so the
// app's sync start and the model calls share one sign in.
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it, vi } from 'vitest';
import { HybridError, type AiBackend, type AiModel, type InstanceParams } from '@kit/index';
import { createFakeBackend } from '@kit/testing';
import { oneAtATime, signedInFirst } from '../../src/ai/signedInFirst';

const params = (cloud: boolean) => ({ mode: cloud ? 'ONLY_IN_CLOUD' : 'ONLY_ON_DEVICE', cloudModel: cloud ? 'm' : null, expectedInputs: ['text'], cloudTimeoutMs: 1000 }) as never;

function rig(online = true) {
  const backend = createFakeBackend();
  backend.setDeviceState('available');
  let user: string | null = null;
  const f = { signIns: 0, userAtCall: [] as boolean[] };
  const signIn = oneAtATime(async () => { f.signIns++; await new Promise((r) => setTimeout(r, 50)); user = 'u1'; return 'signed_in' as const; });
  const wrapped = signedInFirst(backend, { currentUser: () => user, online: () => online, signIn });
  const calls = backend.calls;
  const push = calls.push.bind(calls);
  calls.push = (...c: Parameters<typeof push>) => { f.userAtCall.push(user !== null); return push(...c); };
  return { backend, wrapped, f, signIn };
}

describe('a Firebase user before a cloud call', () => {
  it('two cloud calls at once with no user yet both wait for one sign in', async () => {
    const { backend, wrapped, f } = rig();
    backend.answer(/./, [{ text: 'a', source: 'cloud' }, { text: 'b', source: 'cloud' }]);
    await Promise.all([wrapped.model(params(true)).generate({ prompt: 'x' } as never), wrapped.model(params(true)).generate({ prompt: 'y' } as never)]);
    expect(f.userAtCall).toEqual([true, true]);
    expect(f.signIns).toBe(1);
  });

  it('a device only call and a call with no signal do not wait for a sign in', async () => {
    const off = rig(false);
    off.backend.answer(/./, [{ text: 'a', source: 'device' }]);
    await off.wrapped.model(params(true)).generate({ prompt: 'x' } as never);
    expect(off.f.signIns).toBe(0);
    const dev = rig(true);
    dev.backend.answer(/./, [{ text: 'a', source: 'device' }]);
    await dev.wrapped.model(params(false)).generate({ prompt: 'x' } as never);
    expect(dev.f.signIns).toBe(0);
  });

  it('the sync start and a model call share one sign in', async () => {
    const { signIn, f } = rig();
    await Promise.all([signIn(), signIn(), signIn()]);
    expect(f.signIns).toBe(1);
  });

  it('the app wraps its Firebase backend and signs in only through the shared sign in', () => {
    const src = readFileSync(join(__dirname, '..', '..', 'src', 'app', 'firebase.ts'), 'utf8');
    expect(src).toMatch(/signedInFirst\(createFirebaseBackend\(kit\.ai\)/);
    expect(src.match(/kit\.signInQuietly\(\)/g)).toHaveLength(1);
    expect(src).toMatch(/oneAtATime\(\(\) => kit\.signInQuietly\(\)\)/);
  });
});

it.each(['generate', 'stream'] as const)('a ready device can %s during a hung sign-in', async (method) => {
  const availability = vi.fn().mockResolvedValue('available');
  vi.stubGlobal('LanguageModel', { availability });
  vi.useFakeTimers();
  try {
    const answer = { text: 'Read.', source: 'device' as const };
    const model: AiModel = { generate: vi.fn().mockResolvedValue(answer), stream: vi.fn().mockResolvedValue(answer) };
    const backend: AiBackend = { model: () => model, initializeDeviceModel: async () => {} };
    const signIn = vi.fn(() => new Promise<never>(() => {}));
    const params: InstanceParams = { mode: 'PREFER_ON_DEVICE', cloudModel: null, expectedInputs: ['text'], outputLanguage: 'es', cloudTimeoutMs: 45_000 };
    const wrapped = signedInFirst(backend, { currentUser: () => null, online: () => true, signIn }).model(params);
    const signal = new AbortController().signal;
    const input = { prompt: 'Read this.' };
    const onChunk = vi.fn();
    const done = vi.fn();
    void (method === 'generate' ? wrapped.generate(input, signal) : wrapped.stream(input, onChunk, signal)).then(done);
    await vi.advanceTimersByTimeAsync(0);
    expect(done).toHaveBeenCalledWith(answer);
    expect(signIn).toHaveBeenCalledOnce();
    expect(availability).toHaveBeenCalledWith(expect.objectContaining({ expectedOutputs: [{ type: 'text', languages: ['es'] }] }));
    expect(model[method]).toHaveBeenCalledWith(...(method === 'generate' ? [input, signal] : [input, onChunk, signal]));
  } finally {
    vi.useRealTimers();
    vi.unstubAllGlobals();
  }
});

it('ends a cloud-only wait after eight seconds without calling the model', async () => {
  vi.useFakeTimers();
  try {
    const { backend } = rig();
    const wrapped = signedInFirst(backend, { currentUser: () => null, online: () => true, signIn: () => new Promise<never>(() => {}) });
    const failed = vi.fn();
    void wrapped.model(params(true)).generate({ prompt: 'Read this.' }).catch(failed);
    await vi.advanceTimersByTimeAsync(7999);
    expect(failed).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(1);
    expect(failed).toHaveBeenCalledWith(expect.any(HybridError));
    expect(failed).toHaveBeenCalledWith(expect.objectContaining({ kind: 'offline', message: 'Still waiting for sign in.' }));
    expect(backend.calls).toHaveLength(0);
  } finally {
    vi.useRealTimers();
  }
});
