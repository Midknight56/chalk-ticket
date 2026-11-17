// Where the web kit is read from. The kit lane vendors it into web/kit/ (this app never edits that folder).
// Until it lands, a developer may point KIT_DIR at the kit's own source (hybrid-kit/web/src).
import { existsSync } from 'node:fs';
import { resolve } from 'node:path';

export function kitDir(webDir: string): string {
  const vendored = resolve(webDir, 'kit');
  if (existsSync(resolve(vendored, 'index.ts'))) return vendored;
  const fromEnv = process.env.KIT_DIR;
  if (fromEnv && existsSync(resolve(fromEnv, 'index.ts'))) return resolve(fromEnv);
  const sibling = resolve(webDir, '../../hybrid-kit-web/web/src');
  if (existsSync(resolve(sibling, 'index.ts'))) return sibling;
  throw new Error('The web kit is not in web/kit/ yet. Set KIT_DIR to hybrid-kit/web/src.');
}
