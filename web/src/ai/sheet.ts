// The What goes up sheet (16.A7): the ask the kit's preview calls before any cloud call. app.consent holds the one ask
// on screen; its answer settles that ask's promise.
import type { PayloadDescription, PreviewDecision } from '@kit/index';
import type { App } from '../app/app';

export function createSheetAsk(app: Pick<App, 'usage' | 'consent' | 'lastPayload' | 'work'>): (d: PayloadDescription) => Promise<PreviewDecision> {
  const show = (d: PayloadDescription) => new Promise<PreviewDecision>((resolve) => {
    app.usage.count('preview_shown');
    app.consent.value = {
      text: d.text,
      answer: (x) => {
        app.consent.value = null;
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
