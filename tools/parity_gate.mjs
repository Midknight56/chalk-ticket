// T-17 (spec 9a, build list 10): parity of the typed answers. For read, read-whole, prices and copy, the field names,
// the value lists and the list sizes in the Kotlin classes (android .../ai/Answers.kt), the Swift types (ios
// ChalkTicket/AI) and the wire file (shared/schemas/ai/*.wire.json) are the same. One changed value in one place fails.
//
// A native type may leave a value list or a list size out of its guide (the cloud refuses a guide schema with limits:
// "too many states for serving"). It then has to keep it another way, and this gate checks that way:
//   cap      a named constant the code caps the answer with must equal the wire file's maxItems;
//   runtime  the source must load the wire file itself at run time (equal by construction).
// A device-only shape may ask for fewer rows a call than the wire file allows ("perCall"); never more.
//
// Run from the repo root: node tools/parity_gate.mjs   Exit 0 pass, 1 fail. Self test: node tools/parity_gate.mjs --self-test
import { readFileSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const KT = 'android/app/src/main/kotlin/com/midknightltd/chalkticket/ai/Answers.kt';
const SW = { read: 'ios/ChalkTicket/AI/ReadAnswer.swift', prices: 'ios/ChalkTicket/AI/PriceService.swift', copy: 'ios/ChalkTicket/AI/CopyService.swift', readService: 'ios/ChalkTicket/AI/ReadService.swift', second: 'ios/ChalkTicket/AI/SecondReader.swift' };

/** Each feature: its wire file, the list field, and on each platform the answer type, its row type and how it keeps the size. */
const FEATURES = [
  { name: 'read', wire: 'read.wire.json', list: 'lines',
    kotlin: { type: 'ReadAnswer', row: 'ReadLine' },
    swift: [{ type: 'ReadAnswer', row: 'ReadRow', size: { runtime: [SW.readService, '"read.wire.json"'] } },
      { type: 'DeviceReadAnswer', row: 'ReadRow' }] },
  { name: 'read-whole', wire: 'read-whole.wire.json', list: 'lines',
    kotlin: { type: 'ReadWholeAnswer', row: 'ReadLine', size: { cap: 'MAX_LINES' } },
    swift: [{ type: 'ReadAnswer', row: 'ReadRow', size: { runtime: [SW.second, '"read-whole.wire.json"'] } }] },
  { name: 'prices', wire: 'prices.wire.json', list: 'rows',
    kotlin: { type: 'PricesAnswer', row: 'PriceLine', size: { cap: 'MAX_PRICE_ROWS' } },
    swift: [{ type: 'PricesAnswer', row: 'PriceWire', values: { runtime: [SW.prices, '"schemas/ai/prices.wire.json"'] }, size: { cap: 'maxRows' } }] },
  { name: 'copy', wire: 'copy.wire.json', list: 'sentences',
    kotlin: { type: 'CopyAnswer' },
    swift: [{ type: 'CopyAnswer', size: { cap: 'cloudChunk' } }, { type: 'DeviceCopyAnswer', size: { perCall: true } }] },
];

const read = (p, files) => files?.[p] ?? readFileSync(join(root, p), 'utf8');
const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);

/** The wire file: list maxItems, row field names, and each row field's value list. */
function wireShape(json, list) {
  const l = json.properties[list];
  const items = l.items ?? {};
  const fields = items.properties ? Object.keys(items.properties) : null;
  const values = {};
  for (const [k, v] of Object.entries(items.properties ?? {})) if (v.enum) values[k] = v.enum;
  return { top: Object.keys(json.properties), max: l.maxItems, fields, values };
}

/** A Kotlin data class body by name: each val with its @Guide enumValues and maxItems. */
function kotlinClass(src, name) {
  const m = src.match(new RegExp(`data class ${name}\\(([\\s\\S]*?)\\n\\)`));
  if (!m) return null;
  const fields = []; const values = {}; const max = {};
  let guide = '';
  for (const line of m[1].split('\n')) {
    const g = line.match(/@Guide\((.*)\)\s*$/);
    if (g) { guide = g[1]; continue; }
    const v = line.match(/^\s*val (\w+):/);
    if (!v) continue;
    fields.push(v[1]);
    const e = guide.match(/enumValues = \[([^\]]*)\]/);
    if (e) values[v[1]] = [...e[1].matchAll(/"([^"]*)"/g)].map((x) => x[1]);
    const mi = guide.match(/maxItems = (\d+)/);
    if (mi) max[v[1]] = Number(mi[1]);
    guide = '';
  }
  return { fields, values, max };
}

/** A Swift @Generable struct by name: each var with its @Guide .anyOf list (resolved from an enum of static lists) and .maximumCount. */
function swiftStruct(src, name, lists) {
  const m = src.match(new RegExp(`struct ${name}\\b[^{]*\\{([\\s\\S]*?)\\n\\}`));
  if (!m) return null;
  const fields = []; const values = {}; const max = {};
  for (const line of m[1].split('\n')) {
    const v = line.match(/^\s*(@Guide\(([^)]*\)?)\)\s*)?var (\w+):/);
    if (!v || line.slice(v.index + v[0].length).includes('{')) continue; // a computed property is not a field
    fields.push(v[3]);
    const g = v[2] ?? '';
    const any = g.match(/\.anyOf\((\w+)\.(\w+)\)/);
    if (any) values[v[3]] = lists[`${any[1]}.${any[2]}`] ?? [`(unknown ${any[1]}.${any[2]})`];
    const mc = g.match(/\.maximumCount\((\d+)\)/);
    if (mc) max[v[3]] = Number(mc[1]);
  }
  return { fields, values, max };
}

/** Swift `enum X { static let y = [...] }` lists, as "X.y". */
function swiftLists(src) {
  const out = {};
  for (const e of src.matchAll(/enum (\w+) \{([\s\S]*?)\n\}/g)) {
    for (const s of e[2].matchAll(/static let (\w+) = \[([\s\S]*?)\]/g)) out[`${e[1]}.${s[1]}`] = [...s[2].matchAll(/"([^"]*)"/g)].map((x) => x[1]);
  }
  return out;
}

const num = (m) => (m ? Number(m[1]) : undefined);
const kotlinCap = (src, name) => num(src.match(new RegExp(`const val ${name} = (\\d+)`)));
const swiftCap = (src, name) => num(src.match(new RegExp(`static let ${name} = (\\d+)`)));

/**
 * Gaps only the iPhone lane can fix, each with its CH-IOS-GAPS row. The gate names them and does not fail on them; it
 * fails when one is gone, so the entry is taken out with the fix.
 */
const KNOWN_GAPS = [
  { gap: 'CH-IOS-GAPS 24.2', fault: 'prices (Swift): PricesAnswer rows size none (maxRows) differs from prices.wire.json maxItems 60' },
];
const unknown = (faults) => faults.filter((f) => !KNOWN_GAPS.some((k) => k.fault === f));

export function check(files) {
  const faults = [];
  const kt = read(KT, files);
  const swSrc = Object.fromEntries(Object.entries(SW).map(([k, p]) => [k, read(p, files)]));
  const lists = swiftLists(swSrc.read);
  for (const f of FEATURES) {
    const w = wireShape(JSON.parse(read(`shared/schemas/ai/${f.wire}`, files)), f.list);
    const where = (p) => `${f.name} (${p})`;
    // Kotlin
    const ka = kotlinClass(kt, f.kotlin.type);
    if (!ka) faults.push(`${where('Kotlin')}: no data class ${f.kotlin.type} in ${KT}`);
    else {
      if (!same(ka.fields, w.top)) faults.push(`${where('Kotlin')}: ${f.kotlin.type} fields ${ka.fields} differ from ${f.wire} ${w.top}`);
      const kmax = ka.max[f.list] ?? (f.kotlin.size?.cap ? kotlinCap(kt, f.kotlin.size.cap) : undefined);
      if (kmax !== w.max) faults.push(`${where('Kotlin')}: ${f.list} size ${kmax ?? 'none'}${f.kotlin.size?.cap && ka.max[f.list] === undefined ? ` (${f.kotlin.size.cap})` : ''} differs from ${f.wire} maxItems ${w.max}`);
      if (f.kotlin.row) {
        const kr = kotlinClass(kt, f.kotlin.row);
        if (!kr) faults.push(`${where('Kotlin')}: no data class ${f.kotlin.row}`);
        else {
          if (!same(kr.fields, w.fields)) faults.push(`${where('Kotlin')}: ${f.kotlin.row} fields ${kr.fields} differ from ${f.wire} ${w.fields}`);
          for (const [k, list] of Object.entries(w.values)) if (!same(kr.values[k], list)) faults.push(`${where('Kotlin')}: ${f.kotlin.row}.${k} values ${kr.values[k] ?? 'none'} differ from ${f.wire} ${list}`);
          for (const k of Object.keys(kr.values)) if (!w.values[k]) faults.push(`${where('Kotlin')}: ${f.kotlin.row}.${k} has a value list the wire file has not`);
        }
      }
    }
    // Swift
    for (const s of f.swift) {
      const srcName = f.name.startsWith('read') ? 'read' : f.name;
      const src = swSrc[srcName];
      const sa = swiftStruct(src, s.type, lists);
      if (!sa) { faults.push(`${where('Swift')}: no struct ${s.type}`); continue; }
      if (!same(sa.fields, w.top)) faults.push(`${where('Swift')}: ${s.type} fields ${sa.fields} differ from ${f.wire} ${w.top}`);
      let smax = sa.max[f.list];
      if (smax === undefined && s.size?.cap) smax = swiftCap(src, s.size.cap);
      if (s.size?.runtime) {
        const [p, needle] = s.size.runtime;
        if (!swSrc[Object.keys(SW).find((k) => SW[k] === p)].includes(needle)) faults.push(`${where('Swift')}: ${s.type} keeps no size: ${p} does not load ${needle}`);
      } else if (s.size?.perCall) {
        if (!(smax >= 1 && smax <= w.max)) faults.push(`${where('Swift')}: ${s.type} asks for ${smax ?? 'any number of'} ${f.list} a call, outside 1 to ${f.wire} maxItems ${w.max}`);
      } else if (smax !== w.max) faults.push(`${where('Swift')}: ${s.type} ${f.list} size ${smax ?? 'none'}${s.size?.cap ? ` (${s.size.cap})` : ''} differs from ${f.wire} maxItems ${w.max}`);
      if (s.row) {
        const sr = swiftStruct(src, s.row, lists);
        if (!sr) { faults.push(`${where('Swift')}: no struct ${s.row}`); continue; }
        if (!same(sr.fields, w.fields)) faults.push(`${where('Swift')}: ${s.row} fields ${sr.fields} differ from ${f.wire} ${w.fields}`);
        if (s.values?.runtime) {
          const [p, needle] = s.values.runtime;
          if (!read(p, files).includes(needle)) faults.push(`${where('Swift')}: ${s.row} keeps no value lists: ${p} does not load ${needle}`);
        } else {
          for (const [k, list] of Object.entries(w.values)) if (!same(sr.values[k], list)) faults.push(`${where('Swift')}: ${s.row}.${k} values ${sr.values[k] ?? 'none'} differ from ${f.wire} ${list}`);
        }
        for (const k of Object.keys(sr.values)) if (!w.values[k]) faults.push(`${where('Swift')}: ${s.row}.${k} has a value list the wire file has not`);
      }
    }
  }
  return faults;
}

/** One changed value in one place, in each of the three places, must fail. */
function selfTest() {
  const base = {};
  for (const p of [KT, ...Object.values(SW), ...FEATURES.map((f) => `shared/schemas/ai/${f.wire}`)]) base[p] = read(p);
  const plants = [
    ['wire value', `shared/schemas/ai/read.wire.json`, (s) => s.replace('"leg_hem"', '"leg_hems"')],
    ['wire size', `shared/schemas/ai/copy.wire.json`, (s) => s.replace('"maxItems": 6', '"maxItems": 7')],
    ['Kotlin value', KT, (s) => s.replace('"take_in", "let_out", "taper"', '"take_in", "taper", "let_out"')],
    ['Kotlin size', KT, (s) => s.replace('const val MAX_PRICE_ROWS = 60', 'const val MAX_PRICE_ROWS = 61')],
    ['Kotlin field', KT, (s) => s.replace('val basis: String', 'val base: String')],
    ['Swift value', SW.read, (s) => s.replace('static let units = ["cm", "in", "none"]', 'static let units = ["cm", "in"]')],
    ['Swift size', SW.read, (s) => s.replace('@Guide(.maximumCount(4))', '@Guide(.maximumCount(5))')],
    ['Swift field', SW.prices, (s) => s.replace('var garment: String', 'var garmentName: String')],
  ];
  let bad = 0;
  const clean = unknown(check(base));
  if (clean.length) { console.log(`self test: the real files fail:\n- ${clean.join('\n- ')}`); bad++; }
  for (const [name, p, f] of plants) {
    const planted = f(base[p]);
    if (planted === base[p]) { console.log(`self test: plant "${name}" did not apply`); bad++; continue; }
    const got = unknown(check({ ...base, [p]: planted }));
    console.log(`${got.length ? 'caught' : 'MISSED'} ${name}: ${got[0] ?? ''}`);
    if (!got.length) bad++;
  }
  return bad;
}

if (process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1]) {
  if (process.argv.includes('--self-test')) {
    const bad = selfTest();
    console.log(bad ? 'parity_gate self test: FAIL' : 'parity_gate self test: PASS');
    process.exit(bad ? 1 : 0);
  }
  const all = check();
  const faults = unknown(all);
  for (const k of KNOWN_GAPS) {
    if (all.includes(k.fault)) console.log(`known iPhone gap (${k.gap}): ${k.fault}`);
    else faults.push(`the known gap ${k.gap} is gone: take it out of KNOWN_GAPS (${k.fault})`);
  }
  if (faults.length) { console.log(`parity_gate: FAIL\n- ${faults.join('\n- ')}`); process.exit(1); }
  console.log(`parity_gate: PASS (${FEATURES.length} answers: read, read-whole, prices, copy, on Kotlin, Swift and the wire files)`);
}
