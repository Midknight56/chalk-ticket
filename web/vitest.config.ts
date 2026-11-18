import { defineConfig } from 'vitest/config';
import preact from '@preact/preset-vite';
import { resolve } from 'node:path';
import { kitDir } from './kitPath.ts';

const web = import.meta.dirname;
const alias = {
  '@shared': resolve(web, '../shared'),
  '@kit': kitDir(web),
};

export default defineConfig({
  resolve: { alias },
  test: {
    projects: [
      {
        resolve: { alias },
        test: { name: 'shared', environment: 'node', include: ['../shared/logic/**/*.test.ts'], root: web },
      },
      {
        plugins: [preact()],
        resolve: { alias },
        server: { fs: { allow: [resolve(web, '..')] } },
        test: {
          name: 'web', environment: 'jsdom', include: ['tests/unit/**/*.test.{ts,tsx}'], root: web,
          setupFiles: ['tests/unit/setup.ts'],
        },
      },
      {
        resolve: { alias },
        test: { name: 'rules', environment: 'node', include: ['tests/rules/**/*.test.ts'], root: web, testTimeout: 20000 },
      },
    ],
  },
});
