import { fireEvent, screen, waitFor, within } from '@testing-library/preact';
import { act } from 'preact/test-utils';
import { expect, it } from 'vitest';
import { createFakeBackend } from '@kit/testing';
import bank from '@shared/fixtures/phone-replay-bank.json';
import type { Garment, Line } from '@shared/logic/types';
import { parseAmountField, type Unit } from '@shared/logic/units';
import { sentenceFor } from '@shared/logic/sentences';
import { startAi } from '../../src/ai/setup';
import { boot } from './helpers';

const backendFor = (entry: (typeof bank)[number]) => {
  const backend = createFakeBackend();
  backend.setDeviceState('available');
  backend.answer(/./, entry.raw.map((raw) => ({
    text: typeof raw === 'string' ? raw : JSON.stringify(raw),
    source: 'device',
  })));
  return backend;
};

it.each(bank.filter((entry) => entry.read === 'c1_read'))('replays $id in the fitting review', async (entry) => {
  localStorage.clear();
  let ticketId = '';
  let fittingId = '';
  const { app, repo } = await boot('/', async (work) => {
    await work.updateShop({ deviceOnly: true, unit: entry.unit as Unit });
    const ticket = await work.newTicket({
      garment: entry.garment as Garment, label: '', dueDate: '2026-11-20', rush: false,
    });
    const fitting = work.newFitting(ticket, entry.input);
    await work.saveFitting(ticket, fitting);
    ticketId = ticket.id;
    fittingId = fitting.id;
  }, { online: false });

  const backend = backendFor(entry);
  const { gate, hooks } = startAi(app, { backend, languageModel: backend.languageModel });
  const expected = entry.shown.web;
  await act(async () => {
    await gate.refresh();
    app.go(`/t/${ticketId}/review/${fittingId}`);
    hooks.startRead(ticketId, fittingId);
  });
  await waitFor(() => {
    expect(hooks.progress(fittingId)).toBeNull();
    const fitting = repo.fittings(ticketId)[0]!;
    const lines = fitting.lines.map(({ id, sourceClauseIds, ...line }: Line) => line);
    expect({ lines, dropped: fitting.dropped, readBy: fitting.readBy }).toEqual({
      lines: expected.lines, dropped: expected.dropped, readBy: expected.readBy,
    });
    const emptyMessage = 'Nothing was read. Add lines by hand, or mark the sentences as remarks.';
    const message = screen.queryByTestId('read-error')?.textContent
      ?? screen.queryByText(emptyMessage)?.textContent ?? '';
    expect(message).toBe(expected.message);
  });
  const expectedCalls = entry.id === 's3-note-emoji' ? 1 : entry.raw.length;
  expect(backend.calls.map(({ mode, source }) => ({ mode, source }))).toEqual(
    Array.from({ length: expectedCalls }, () => ({ mode: 'ONLY_ON_DEVICE', source: 'device' })),
  );
});

it.each(bank.filter((entry) => entry.read === 'c7_copy'))('replays $id in the customer copy', async (entry) => {
  localStorage.clear();
  let ticketId = '';
  const { app, work } = await boot('/', async (work) => {
    await work.updateShop({ deviceOnly: true, unit: entry.unit as Unit });
    const ticket = await work.newTicket({
      garment: entry.garment as Garment, label: '', dueDate: '2026-11-20', rush: false,
    });
    let fitting = work.newFitting(ticket, '');
    for (const line of entry.lines!) {
      const spec = line as { part: Line['part']; op: Line['op']; side: Line['side']; amount?: string; unit?: Unit; basis?: Line['basis'] };
      const amount = spec.amount === undefined ? undefined : parseAmountField(spec.amount);
      if (amount && !amount.ok) throw new Error(`Invalid amount in ${entry.id}`);
      fitting = work.putLine(fitting, {
        ...spec, unit: spec.unit ?? 'none', basis: spec.basis ?? 'unstated',
        amount: amount?.value === undefined ? undefined : amount.value.num / amount.value.den,
        amountText: spec.amount,
      });
    }
    await work.saveFitting(ticket, {
      ...fitting, status: 'confirmed', lines: fitting.lines.map((line) => ({ ...line, status: 'confirmed' })),
    });
    ticketId = ticket.id;
  }, { online: false });

  const backend = backendFor(entry);
  const { gate } = startAi(app, { backend, languageModel: backend.languageModel });
  const expected = entry.shown.web;
  expect(work.stateLines(ticketId).map(sentenceFor)).toEqual(expected.source);
  await act(async () => {
    await gate.refresh();
    app.go(`/t/${ticketId}/copy`);
  });
  const language = await screen.findByRole('button', { name: entry.language === 'fr' ? 'Français' : 'Español' });
  fireEvent.click(language);
  const explanation = await screen.findByTestId('copy-explained');
  expect(within(explanation).getAllByRole('paragraph').map((node) => node.textContent)).toEqual(expected.sentences);
  expect(backend.calls.map(({ mode, source, outputLanguage }) => ({ mode, source, outputLanguage }))).toEqual(
    entry.raw.map(() => ({ mode: 'ONLY_ON_DEVICE', source: 'device', outputLanguage: entry.language })),
  );
});
