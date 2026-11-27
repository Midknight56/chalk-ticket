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
  it('spec 5c: a timeout, a busy phone, a phone at its limit and a missing model each say their own sentence', () => {
    const words = strings as Record<string, string>;
    expect(words[errorKey(new HybridError('timeout', 't'))]).toBe('This sentence was not read.');
    expect(words[errorKey(new HybridError('device_busy', 'b'))]).toBe('This device is busy. Try again in a minute.');
    expect(words[errorKey(new HybridError('device_quota', 'q'))]).toBe('This device has read all it can for now.');
    expect(words[errorKey(new HybridError('device_missing', 'm'))]).toBe('The model is not ready on this device.');
  });
  it('a schema refusal, a 403 or any other error says the read failed', () => {
    for (const k of ['bad_output', 'auth', 'other']) expect(errorKey(new HybridError(k as never, k))).toBe('s6.readFailed');
    expect(errorKey(new Error('x'))).toBe('s6.readFailed');
    expect((strings as Record<string, string>)['s6.readFailed']).toBe('This note could not be read. Try again, or add lines by hand.');
  });
});
