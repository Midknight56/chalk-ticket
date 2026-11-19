// R-20 on web (spec C: "Kill after S5 says saved; restart. Masked local draft restored exactly."). Through the real S5
// screen: the note holds the customer's name, a phone number, accents, a fraction, a line break and two spaces. Once S5
// shows "Saved", the page dies (the app is unmounted and booted again over the same saved store, nothing remembered).
// The field then holds the masked draft, every character the same, and no name or number.
import { describe, expect, it } from 'vitest';
import { cleanup, fireEvent, screen, waitFor } from '@testing-library/preact';
import { createMemoryStore } from '@kit/index';
import { mask } from '@shared/logic/mask';
import { normalizeNote } from '@shared/logic/chunk';
import { boot } from './helpers';
import { t } from '../../src/strings';

describe('R-20 a killed page brings back the masked draft', { timeout: 20_000 }, () => {
  it('after S5 says saved, a restart shows the masked draft exactly', async () => {
    const kv = createMemoryStore();
    let tid = '';
    let fid = '';
    await boot('/queue', async (work) => {
      const tk = await work.newTicket({ garment: 'trousers', label: 'Grey suit', dueDate: '2026-11-20', rush: false, customer: { name: 'Ana Ruiz', phone: '555 0100' } });
      const f = work.newFitting(tk, '');
      await work.saveFitting(tk, f);
      tid = tk.id; fid = f.id;
    }, { kv });
    window.location.hash = `/t/${tid}/note/${fid}`;
    const box = await waitFor(() => screen.getByRole('textbox', { name: t('s5.title', { n: 1 }) })) as HTMLTextAreaElement;
    const typed = 'Ana Ruiz, call 902 555 0142.\nTake in waist ½ in  café hem, left sleeve 1.5 cm.';
    fireEvent.input(box, { target: { value: typed } });
    await waitFor(() => screen.getByText(t('s5.saved')), { timeout: 3000 });

    const masked = normalizeNote(mask(typed, 'Ana Ruiz'));
    expect(masked).not.toContain('Ana Ruiz');
    expect(masked).not.toContain('0142');
    expect(masked).toContain('½ in  café');

    // The page dies.
    cleanup();
    const b2 = await boot(`/t/${tid}/note/${fid}`, undefined, { kv, shop: false });
    expect(b2.repo.fittings(tid).find((x) => x.id === fid)?.noteText).toBe(masked);
    const again = await waitFor(() => screen.getByRole('textbox', { name: t('s5.title', { n: 1 }) })) as HTMLTextAreaElement;
    expect(again.value).toBe(masked);
  });
});
