import { defineConfig } from 'vite';
import preact from '@preact/preset-vite';
import { resolve } from 'node:path';
import { kitDir } from './kitPath.ts';
import { readFileSync } from 'node:fs';
import { privacyPlugin } from './privacy-page.mjs';
import { swPlugin } from './sw-plugin.mjs';

const web = import.meta.dirname;
// Mode "testbuild": the scripted model and the sample records, no Firebase, built to dist-test (port 4175).
// The release build (default mode) never contains either.
export default defineConfig(({ mode }) => {
  const test = mode === 'testbuild';
  return {
    plugins: [preact(), privacyPlugin({ policyPath: resolve(web, '../PRIVACY.md'), appName: JSON.parse(readFileSync(resolve(web, '../shared/rules/strings.en.json'), 'utf8'))['app.name'] }), swPlugin()],
    resolve: { alias: { '@shared': resolve(web, '../shared'), '@kit': kitDir(web) } },
    server: { port: 4170, strictPort: true, fs: { allow: [resolve(web, '..')] } },
    preview: { port: test ? 4175 : 4171, strictPort: true },
    build: { outDir: test ? 'dist-test' : 'dist', emptyOutDir: true, sourcemap: false, target: 'es2022' },
    ...(test ? {
      define: { 'import.meta.env.VITE_TEST_MODEL': '"1"', 'import.meta.env.VITE_FB_API_KEY': '""' },
    } : {}),
  };
});
