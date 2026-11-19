// C8 (spec 1255, 1256): when the device model is ready, a read goes to the cloud only for a part the device cannot
// read. Its What goes up sheet says "If this device cannot read a part, this goes to the cloud:" and its button is
// "Send if needed". With no device model, and for every other feature, the sheet keeps "This will be sent to the
// cloud:" and "Send".
import { describe, expect, it } from 'vitest';
import { render, screen } from '@testing-library/preact';
import { boot } from './helpers';
import { createSheetAsk } from '../../src/ai/sheet';
import { WhatGoesUp } from '../../src/screens/S17WhatGoesUp';
import { t } from '../../src/strings';

describe('the read sheet words when the device model is ready (C8)', () => {
  it('a read with the device model ready asks with the fallback words; other features and no model do not', async () => {
    const b = await boot('/queue');
    let ready = true;
    const ask = createSheetAsk(b.app, () => ready);
    void ask({ feature: 'c4_read_whole', text: 'the read prompt' } as never);
    await Promise.resolve();
    expect(b.app.consent.value?.fallback).toBe(true);
    b.app.consent.value?.answer('not_now');
    void ask({ feature: 'c5_second', text: 'the second reader' } as never);
    await new Promise((r) => setTimeout(r, 0));
    expect(b.app.consent.value?.fallback).toBeFalsy();
    b.app.consent.value?.answer('not_now');
    ready = false;
    void ask({ feature: 'c1_read', text: 'a short read' } as never);
    await new Promise((r) => setTimeout(r, 0));
    expect(b.app.consent.value?.fallback).toBeFalsy();
    b.app.consent.value?.answer('not_now');
  });

  it('the sheet shows the fallback intro and Send if needed', () => {
    render(<WhatGoesUp text="Read this note." fallback onSend={() => {}} onSkip={() => {}} onDeviceOnly={() => {}} />);
    expect(screen.getByText(t('s17.introFallback'))).toBeTruthy();
    expect(screen.getByRole('button', { name: t('s17.sendIfNeeded') })).toBeTruthy();
    expect(screen.queryByText(t('s17.intro'))).toBeNull();
    expect(screen.queryByRole('button', { name: t('s17.send') })).toBeNull();
  });
});
