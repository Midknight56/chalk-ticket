// Spec 16.A15 "Print cancel": web may confirm only "Print dialog opened", never that paper was printed.
import { describe, expect, it, vi } from 'vitest';
import { fireEvent, screen, waitFor } from '@testing-library/preact';
import { boot } from './helpers';
import { seed } from '../../src/dev/seed';
import { t } from '../../src/strings';

async function seeded(path: (s: Awaited<ReturnType<typeof seed>>) => string) {
  let s!: Awaited<ReturnType<typeof seed>>;
  const b = await boot('/queue', async (work, repo) => { s = await seed({ work, repo }); });
  window.location.hash = path(s);
  return { ...b, s };
}

describe('the job ticket print (S10)', { timeout: 20_000 }, () => {
  it('after Print, says only that the print dialog opened', async () => {
    const print = vi.spyOn(window, 'print').mockImplementation(() => {});
    const { repo, s } = await seeded(() => '/queue');
    const vid = repo.ticket(s.approved.id)!.currentVersionId!;
    window.location.hash = `/t/${s.approved.id}/v/${vid}`;
    const btn = await waitFor(() => screen.getByRole('button', { name: t('common.print') }));
    expect(screen.queryByText(t('s10.printOpened'))).toBeNull();
    fireEvent.click(btn);
    expect(print).toHaveBeenCalledTimes(1);
    const line = await waitFor(() => screen.getByText(t('s10.printOpened')));
    expect(line.getAttribute('role')).toBe('status');
    print.mockRestore();
  });
  it('a print that throws says nothing about the dialog', async () => {
    const print = vi.spyOn(window, 'print').mockImplementation(() => { throw new Error('blocked'); });
    const { repo, s } = await seeded(() => '/queue');
    const vid = repo.ticket(s.approved.id)!.currentVersionId!;
    window.location.hash = `/t/${s.approved.id}/v/${vid}`;
    fireEvent.click(await waitFor(() => screen.getByRole('button', { name: t('common.print') })));
    await new Promise((r) => setTimeout(r, 50));
    expect(screen.queryByText(t('s10.printOpened'))).toBeNull();
    print.mockRestore();
  });
});
