// W3 (spec 292, 3441; 16.A7): the What goes up sheet for the customer copy (C7, fixed text the code builds) may offer
// "Do not show this again". Ticked and sent, the choice is kept, so the next customer copy goes up without the sheet.
// Every other feature asks each time, so the box never shows for them.
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, render, screen } from '@testing-library/preact';
import { createMemoryStore, createPreview } from '@kit/index';
import { boot } from './helpers';
import { createSheetAsk } from '../../src/ai/sheet';
import { canRememberFeature } from '../../src/ai/setup';
import { WhatGoesUp } from '../../src/screens/S17WhatGoesUp';
import { t } from '../../src/strings';

const copy = { feature: 'c7_copy', kind: 'text', text: 'Shorten the hem 2 cm.', attachments: [], bytes: 21, modelName: null } as never;
const read = { feature: 'c1_read', kind: 'text', text: 'the read prompt', attachments: [], bytes: 15, modelName: null, canRemember: false } as never;

describe('Do not show this again for the customer copy (W3)', () => {
  it('the box shows only when the feature may remember', () => {
    const { unmount } = render(<WhatGoesUp text="x" canRemember onSend={() => {}} onSkip={() => {}} onDeviceOnly={() => {}} />);
    expect(screen.getByRole('checkbox', { name: t('s17.dontShow') })).toBeTruthy();
    unmount();
    render(<WhatGoesUp text="x" onSend={() => {}} onSkip={() => {}} onDeviceOnly={() => {}} />);
    expect(screen.queryByRole('checkbox', { name: t('s17.dontShow') })).toBeNull();
  });

  it('ticked and sent, the next customer copy goes up with no sheet; a read still asks', async () => {
    const b = await boot('/queue');
    let preview: ReturnType<typeof createPreview> | null = null;
    const ask = createSheetAsk(b.app, () => false, (f) => preview!.setDontAsk(f, true));
    preview = createPreview({ store: createMemoryStore(), ask, canRemember: canRememberFeature });
    const first = preview.confirm(copy);
    await vi.waitFor(() => expect(b.app.consent.value?.canRemember).toBe(true));
    b.app.consent.value!.answer('send', true);
    expect(await first).toBe('send');
    const second = await preview.confirm(copy);
    expect(second).toBe('send');
    expect(b.app.consent.value).toBeNull();
    const r = preview.confirm(read);
    await vi.waitFor(() => expect(b.app.consent.value).not.toBeNull());
    expect(b.app.consent.value?.canRemember).toBeFalsy();
    b.app.consent.value!.answer('not_now', true);
    expect(await r).toBe('not_now');
  });

  it('the sheet passes the tick with Send', () => {
    const onSend = vi.fn();
    render(<WhatGoesUp text="x" canRemember onSend={onSend} onSkip={() => {}} onDeviceOnly={() => {}} />);
    fireEvent.click(screen.getByRole('checkbox', { name: t('s17.dontShow') }));
    fireEvent.click(screen.getByRole('button', { name: t('s17.send') }));
    expect(onSend).toHaveBeenCalledWith(true);
  });
});
