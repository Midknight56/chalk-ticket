import { defineConfig } from 'vite';
import preact from '@preact/preset-vite';
import { resolve } from 'node:path';
import { kitDir } from './kitPath.ts';

const web = import.meta.dirname;
export default defineConfig({
  plugins: [preact()],
  resolve: { alias: { '@shared': resolve(web, '../shared'), '@kit': kitDir(web) } },
  server: { port: 5183, strictPort: true, fs: { allow: [resolve(web, '..')] } },
  preview: { port: 5184, strictPort: true },
  build: { outDir: 'dist', emptyOutDir: true, sourcemap: false, target: 'es2022' },
});
