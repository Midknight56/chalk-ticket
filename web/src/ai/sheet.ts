// The What goes up sheet (16.A7): the ask the kit's preview calls before any cloud call. app.consent holds the one ask
// on screen; its answer settles that ask's promise.
import type { PayloadDescription, PreviewDecision } from '@kit/index';
import type { App } from '../app/app';
import repairTxt from '@shared/prompts/repair.txt?raw';
import { t } from '../strings';

/**
 * Spec line 3439: a read's preview includes the repair content, since a cloud read may send it once (spec 5d). Its two
 * slots show as plain words, so the person never sees braces; the real count and quotes go in only if it is sent.
 */
export function repairShown(feature: string): string | undefined {
  if (feature !== 'c1_read' && feature !== 'c4_read_whole') return undefined;
  return repairTxt.trimEnd().replace('{N}', t('s17.repairCount')).replace('{LIST}', t('s17.repairList'));
}

/**
 * [deviceReady]: C8 (spec 1255, 1256), a read with the device model ready goes up only for a part the device cannot
 * read, so its sheet says "If this device cannot read a part..." and "Send if needed".
 * [dontAsk]: W3 (spec 292, 3441), keeps "Do not show this again" for a feature that may remember a yes (C7 only).
 */
export function createSheetAsk(app: Pick<App, 'usage' | 'consent' | 'lastPayload' | 'work'>, deviceReady: () => boolean = () => false, dontAsk?: (feature: string) => unknown): (d: PayloadDescription) => Promise<PreviewDecision> {
  const show = (d: PayloadDescription) => new Promise<PreviewDecision>((resolve) => {
    app.usage.count('preview_shown');
    const repair = repairShown(d.feature);
    const fallback = (d.feature === 'c1_read' || d.feature === 'c4_read_whole') && deviceReady();
    app.consent.value = {
      text: d.text,
      ...(repair ? { repair } : {}),
      ...(fallback ? { fallback } : {}),
      ...(dontAsk && d.canRemember !== false ? { canRemember: true } : {}),
      answer: (x, dontShow) => {
        app.consent.value = null;
        if (x === 'send' && dontShow && dontAsk && d.canRemember !== false) void dontAsk(d.feature);
        if (x === 'send') app.lastPayload.value = { text: d.text, at: new Date().toISOString() };
        if (x === 'not_now') app.usage.count('preview_refused');
        if (x === 'private') { app.usage.count('private_on'); void app.work.updateShop({ deviceOnly: true }); }
        resolve(x);
      },
    };
  });
  // One sheet at a time: the second reader can ask on its own while the person asks for something else, and a second
  // ask written over the first would leave the first waiting for ever. Each ask waits for the one before to settle.
  let turn: Promise<unknown> = Promise.resolve();
  return (d) => {
    const mine = turn.then(() => show(d));
    turn = mine.catch(() => undefined);
    return mine;
  };
}
