// Runs the Firestore rules tests on the emulator. firebase-tools needs Java 21 or newer:
// set JAVA21_HOME to such a JDK when the default java is older. RULES_FILE picks another rules file.
import { spawnSync } from 'node:child_process';
import { delimiter, join } from 'node:path';

const env = { ...process.env };
if (env.JAVA21_HOME) {
  env.JAVA_HOME = env.JAVA21_HOME;
  env.PATH = join(env.JAVA21_HOME, 'bin') + delimiter + (env.PATH ?? env.Path ?? '');
  delete env.Path;
}
const cmd = 'npx --no-install firebase --config ../firebase/firebase.json emulators:exec --only firestore '
  + '--project demo-chalk-ticket "npx vitest run --project rules"';
const r = spawnSync(cmd, { stdio: 'inherit', env, shell: true });
process.exit(r.status ?? 1);
