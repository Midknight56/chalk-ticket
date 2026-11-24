import { describe, expect, it } from 'vitest';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { DEFAULTS } from '../../src/ai/setup';

// The web app uses these model lists until Remote Config loads (and when it cannot load). They must match the shared
// defaults and the live template: gemini-3.5-flash-lite reads first, gemini-4-hydrogen is the second reader. Before,
// web put gemini-4-hydrogen first and gemini-3.8-flash as the second reader.
const allow = JSON.parse(readFileSync(join(__dirname, '..', '..', '..', 'shared', 'rules', 'models.allow.json'), 'utf8')) as { defaults: Record<string, string> };

describe('web model defaults', () => {
  it('match models.allow.json defaults for every model key', () => {
    for (const [key, value] of Object.entries(allow.defaults)) expect([key, (DEFAULTS as Record<string, unknown>)[key]]).toEqual([key, value]);
  });
});
