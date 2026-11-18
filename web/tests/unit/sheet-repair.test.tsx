// Spec C line 3439: the S17 preview for a cloud read shows the repair content too, and counts it in the application
// text bytes. A cloud repair then sends only what the sheet showed plus the model's own quotes.
import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/preact';
import { boot } from './helpers';
import { createSheetAsk, repairShown } from '../../src/ai/sheet';
import { WhatGoesUp, bytesOf } from '../../src/screens/S17WhatGoesUp';
import { t } from '../../src/strings';
import repairTxt from '@shared/prompts/repair.txt?raw';

describe('the repair content on the What goes up sheet (spec line 3439)', () => {
  it('a read shows the repair template; other features do not', () => {
    expect(repairShown('c1_read')).toBe(repairTxt.trimEnd());
    expect(repairShown('c4_read_whole')).toBe(repairTxt.trimEnd());
    expect(repairShown('c5_second')).toBeUndefined();
    expect(repairShown('c7_copy')).toBeUndefined();
  });

  it('the ask for a cloud read carries the repair text to the sheet', async () => {
    const b = await boot('/queue');
    const ask = createSheetAsk(b.app);
    void ask({ feature: 'c4_read_whole', text: 'the read prompt' } as never);
    await Promise.resolve();
    expect(b.app.consent.value?.repair).toBe(repairTxt.trimEnd());
    b.app.consent.value?.answer('not_now');
    void ask({ feature: 'c5_second', text: 'the second reader' } as never);
    await new Promise((r) => setTimeout(r, 0));
    expect(b.app.consent.value?.repair).toBeUndefined();
    b.app.consent.value?.answer('not_now');
  });

  it('the sheet shows the repair text and counts its bytes in the application text', () => {
    const text = 'Read this note.';
    const repair = repairTxt.trimEnd();
    render(<WhatGoesUp text={text} repair={repair} onSend={() => {}} onSkip={() => {}} onDeviceOnly={() => {}} />);
    expect(screen.getByTestId('payload-repair').textContent).toBe(repair);
    expect(screen.getByText(t('s17.repair'))).toBeTruthy();
    expect(screen.getByText(t('s17.repairFill'))).toBeTruthy();
    expect(screen.getByText(t('s17.appText', { n: bytesOf(text) + bytesOf(repair) }))).toBeTruthy();
  });
});
