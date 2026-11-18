// A failed read never shows as "Nothing was read": every kind but quota and offline shows s6.readFailed.
import { describe, expect, it } from 'vitest';
import { HybridError } from '@kit/index';
import { errorKey } from '../../src/ai/hooks';
import strings from '@shared/rules/strings.en.json';

describe('errorKey', () => {
  it('quota and offline keep their own words', () => {
    expect(errorKey(new HybridError('rate_limited', 'q'))).toBe('err.quota');
    expect(errorKey(new HybridError('server_busy', 'q'))).toBe('err.quota');
    expect(errorKey(new HybridError('offline', 'o'))).toBe('s6.waitingCloud');
  });
  it('a schema refusal, a 403, a timeout or any other error says the read failed', () => {
    for (const k of ['bad_output', 'auth', 'timeout', 'other', 'app_check']) expect(errorKey(new HybridError(k as never, k))).toBe('s6.readFailed');
    expect(errorKey(new Error('x'))).toBe('s6.readFailed');
    expect((strings as Record<string, string>)['s6.readFailed']).toBe('The cloud could not read this note. Try again, or add lines by hand.');
  });
});
