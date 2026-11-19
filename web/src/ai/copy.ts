// C7 customer copy (spec 5g): the code built English sentences, numbered, at most 6 a cloud call and 1 a device call.
// Code checks every answer (checkCopy); one retry on the same side, then the English copy stays.
import type { FeatureSpec, Router } from '@kit/index';
import { checkCopy, foldSentences } from '@shared/logic/copyCheck';
import copyTxt from '@shared/prompts/copy.txt?raw';

export const COPY_FEATURES: FeatureSpec[] = [
  { id: 'c7_copy', mode: 'PREFER_IN_CLOUD', modelListKey: 'model_copy', output: 'json', schemaId: 'ai/copy.wire.json' },
];

export type CopyLang = 'es' | 'fr';
const LANGUAGE: Record<CopyLang, string> = { es: 'Spanish', fr: 'French' };

export function copyPrompt(sentences: string[], lang: CopyLang): string {
  const numbered = sentences.map((s, i) => `${i + 1}. ${s}`).join('\n');
  return copyTxt.replaceAll('{LANGUAGE}', () => LANGUAGE[lang]).replace('{NUMBERED}', () => numbered);
}

export type CopyResult = { status: 'ok'; sentences: string[]; device: boolean } | { status: 'failed' } | { status: 'needsSignal' };

const WAIT = new Set(['rate_limited', 'server_busy', 'offline', 'timeout', 'cloud_off', 'declined']);

export async function makeCopy(router: Router, sentences: string[], lang: CopyLang, o: { deviceOnly: boolean; deviceReady: boolean; consentGiven?: boolean }): Promise<CopyResult> {
  const out: string[] = [];
  let device = o.deviceOnly;
  let usedDevice = false;
  let rest = sentences.slice();
  while (rest.length) {
    const chunk = rest.slice(0, device ? 1 : 6);
    const r = await router.runChecked<{ sentences: string[] }>('c7_copy', { prompt: copyPrompt(chunk, lang) }, {
      check: (v) => { const c = checkCopy(chunk, v?.sentences ?? [], lang); return c.ok ? { ok: true } : { ok: false, reason: c.reason }; },
      // The device model answers in the copy's language (Chrome expectedOutputs); the prompt also says it for the cloud.
      opts: { outputLanguage: lang, ...(device ? { mode: 'ONLY_ON_DEVICE' as const } : { deviceAfterCloud: false }), ...(o.consentGiven ? { consentGiven: true } : {}) },
    });
    if (r.ok) {
      out.push(...r.value!.sentences);
      if (r.source === 'device') usedDevice = true;
      rest = rest.slice(chunk.length);
      continue;
    }
    // Every cloud model refused or no signal: once more on the device, one sentence a call, when it is ready.
    if (!device && r.failure && WAIT.has(r.failure) && o.deviceReady) { device = true; continue; }
    return r.failure && WAIT.has(r.failure) ? { status: 'needsSignal' } : { status: 'failed' };
  }
  return { status: 'ok', sentences: out, device: usedDevice };
}

