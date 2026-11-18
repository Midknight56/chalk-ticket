// A cloud model call waits for the Firebase sign in when there is signal (AI Logic answers HTTP 401 "Request is
// missing required authentication credential" to a call with no signed in user). Device only calls and calls with no
// signal do not wait.
import type { AiBackend } from '@kit/index';

/** One run of [fn] at a time: a second caller while it runs gets the same promise. */
export function oneAtATime<T>(fn: () => Promise<T>): () => Promise<T> {
  let running: Promise<T> | null = null;
  return () => {
    if (!running) running = fn().finally(() => { running = null; });
    return running;
  };
}

export function signedInFirst(b: AiBackend, o: { currentUser: () => unknown; online: () => boolean; signIn: () => Promise<unknown> }): AiBackend {
  const ready = async () => { if (!o.currentUser() && o.online()) await o.signIn().catch(() => undefined); };
  return {
    initializeDeviceModel: (p) => b.initializeDeviceModel(p),
    model(params) {
      const m = b.model(params);
      if (params.mode === 'ONLY_ON_DEVICE') return m;
      return {
        generate: async (input, signal) => { await ready(); return m.generate(input, signal); },
        stream: async (input, onChunk, signal) => { await ready(); return m.stream(input, onChunk, signal); },
      };
    },
  };
}
