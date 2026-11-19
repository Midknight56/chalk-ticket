// The web app's error log, as Android's RunTrace (logcat tag ChalkRun). A known fallback writes one line here. Dev and
// test builds print it to the console with the tag; a release build prints nothing. Tests set `sink` to read the lines.
export const runTrace = {
  sink: null as ((line: string) => void) | null,
  log(line: string): void {
    if (runTrace.sink) { runTrace.sink(line); return; }
    if (import.meta.env.MODE !== 'production') console.warn(`[ChalkRun] ${line}`);
  },
};
