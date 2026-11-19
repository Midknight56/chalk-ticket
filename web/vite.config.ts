import { defineConfig } from 'vite';
import preact from '@preact/preset-vite';
import { resolve } from 'node:path';
import { kitDir } from './kitPath.ts';
import { readFileSync } from 'node:fs';
import { privacyPlugin } from './privacy-page.mjs';
import { swPlugin } from './sw-plugin.mjs';
import { requireKeys } from './kit/requireKeys.mjs';

const web = import.meta.dirname;
// Mode "testbuild": the scripted model and the sample records, no Firebase, built to dist-test (port 4175).
// The release build (default mode) never contains either.
// A production build (the one deployed for judges) stops when a Firebase key is missing; tools/gates/prod_guard.mjs
// proves it, and that the scripted model stays out of it (release_gate runs it).
const REQUIRED_KEYS = ['VITE_FB_API_KEY', 'VITE_FB_APP_ID', 'VITE_FB_AUTH_DOMAIN', 'VITE_FB_PROJECT_ID', 'VITE_RECAPTCHA_ENTERPRISE_SITE_KEY'];

export default defineConfig(({ mode }) => {
  const test = mode === 'testbuild';
  return {
    plugins: [requireKeys({ keys: REQUIRED_KEYS, envDir: web }), preact(), privacyPlugin({ policyPath: resolve(web, '../PRIVACY.md'), appName: JSON.parse(readFileSync(resolve(web, '../shared/rules/strings.en.json'), 'utf8'))['app.name'] }), swPlugin()],
    resolve: { alias: { '@shared': resolve(web, '../shared'), '@kit': kitDir(web) } },
    server: { port: 4170, strictPort: true, fs: { allow: [resolve(web, '..')] } },
    preview: { port: test ? 4175 : 4171, strictPort: true },
    build: { outDir: test ? 'dist-test' : 'dist', emptyOutDir: true, sourcemap: false, target: 'es2022' },
    ...(test ? {
      define: { 'import.meta.env.VITE_TEST_MODEL': '"1"', 'import.meta.env.VITE_FB_API_KEY': '""' },
    } : {}),
  };
});
