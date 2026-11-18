// The What goes up sheet shows one ask at a time. The second reader starts by itself after Confirm, so it can ask
// while the person asks for a customer copy: the second ask waits its turn and is never dropped.
import { describe, expect, it } from 'vitest';
import { effect } from '@preact/signals';
import { boot } from './helpers';
import { createSheetAsk } from '../../src/ai/sheet';

describe('two asks at once', () => {
  it('both get an answer, each shown in turn', async () => {
    const b = await boot('/queue');
    const shown: string[] = [];
    const stop = effect(() => {
      const c = b.app.consent.value;
      // The person answers what is on screen when they tap, not an ask that was replaced.
      if (c) { shown.push(c.text); setTimeout(() => b.app.consent.peek()?.answer('send'), 10); }
    });
    const ask = createSheetAsk(b.app);
    const d = (text: string) => ({ text } as never);
    const both = Promise.all([ask(d('second reader')), ask(d('customer copy'))]);
    const timeout = new Promise((_, no) => setTimeout(() => no(new Error('an ask was never answered')), 2000));
    await expect(Promise.race([both, timeout])).resolves.toEqual(['send', 'send']);
    expect(shown.sort()).toEqual(['customer copy', 'second reader']);
    stop();
  });
});
