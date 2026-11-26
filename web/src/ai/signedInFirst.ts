import { HybridError, hybridParams, type AiBackend, type InstanceParams } from '@kit/index';
import { t } from '../strings';

const SIGN_IN_LIMIT_MS = 8_000;

export class WaitingForSignIn extends HybridError {
  constructor() { super('offline', t('wait.sign_in')); }
}

async function deviceReady(params: InstanceParams): Promise<boolean> {
  try {
    const model = (globalThis as { LanguageModel?: { availability(options: unknown): Promise<string> } }).LanguageModel;
    return await model?.availability(hybridParams(params).onDeviceParams?.createOptions) === 'available';
  } catch {
    return false;
  }
}

/** One run of [fn] at a time: a second caller while it runs gets the same promise. */
export function oneAtATime<T>(fn: () => Promise<T>): () => Promise<T> {
  let running: Promise<T> | null = null;
  return () => {
    if (!running) running = fn().finally(() => { running = null; });
    return running;
  };
}

export function signedInFirst(b: AiBackend, o: { currentUser: () => unknown; online: () => boolean; signIn: () => Promise<unknown> }): AiBackend {
  const needsSignIn = () => !o.currentUser() && o.online();
  const startSignIn = async () => {
    try { await o.signIn(); } catch { /* The model reports any auth error. */ }
  };
  async function beforeCall(params: InstanceParams, signal?: AbortSignal) {
    signal?.throwIfAborted();
    if (!needsSignIn()) return;
    if (params.mode === 'PREFER_ON_DEVICE') {
      const ready = await deviceReady(params);
      signal?.throwIfAborted();
      if (!needsSignIn()) return;
      if (ready) {
        void startSignIn();
        return;
      }
    }

    let timer: ReturnType<typeof setTimeout> | undefined;
    let onAbort: (() => void) | undefined;
    const limit = new Promise<true>((resolve, reject) => {
      timer = setTimeout(() => resolve(true), SIGN_IN_LIMIT_MS);
      if (signal) {
        onAbort = () => reject(signal.reason);
        signal.addEventListener('abort', onAbort, { once: true });
      }
    });
    try {
      const timedOut = await Promise.race([startSignIn(), limit]);
      signal?.throwIfAborted();
      if (timedOut && params.mode === 'ONLY_IN_CLOUD' && needsSignIn()) throw new WaitingForSignIn();
    } finally {
      clearTimeout(timer);
      if (onAbort) signal?.removeEventListener('abort', onAbort);
    }
  }
  return {
    ...b,
    initializeDeviceModel: (p) => b.initializeDeviceModel(p),
    model(params) {
      const m = b.model(params);
      if (params.mode === 'ONLY_ON_DEVICE') return m;
      return {
        generate: async (input, signal) => { await beforeCall(params, signal); return m.generate(input, signal); },
        stream: async (input, onChunk, signal) => { await beforeCall(params, signal); return m.stream(input, onChunk, signal); },
      };
    },
  };
}
