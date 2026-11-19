// Writes every JSON Schema in shared/schemas from one place, with the value lists of
// shared/rules/enums.json written out (spec 16.A10: no PARTS tokens, comments or prose in a schema file).
// Run: node tools/build_schemas.mjs        Check only: node tools/build_schemas.mjs --check
import { readFileSync, writeFileSync, mkdirSync, existsSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const E = JSON.parse(readFileSync(join(root, 'shared/rules/enums.json'), 'utf8'));
const L = JSON.parse(readFileSync(join(root, 'shared/rules/limits.json'), 'utf8'));
const S = 'https://json-schema.org/draft/2020-12/schema';

const id26 = { type: 'string', minLength: 26, maxLength: 26 };
const digest = { type: 'string', minLength: 64, maxLength: 64 };
const time = { type: 'string', minLength: 20, maxLength: 30 };
const date = { type: 'string', minLength: 10, maxLength: 10 };
const str = (max, min) => (min ? { type: 'string', minLength: min, maxLength: max } : { type: 'string', maxLength: max });
const int = (lo, hi) => ({ type: 'integer', minimum: lo, maximum: hi });
const en = (list) => ({ enum: [...list] });
const arr = (items, max, min) => (min ? { type: 'array', minItems: min, maxItems: max, items } : { type: 'array', maxItems: max, items });
const obj = (id, required, properties) => ({
  ...(id ? { $schema: S, $id: id } : {}),
  type: 'object', additionalProperties: false, required, properties,
});
const nm = int(1, L.maxNm);
const remarks = arr(str(280), 20);
const SIDES3 = ['left', 'right', 'none'];
const PRICE_GARMENTS = ['any', ...E.GARMENTS];
const PRICE_PARTS = ['any', ...E.PARTS];

const line = obj('line.schema.json',
  ['id', 'part', 'op', 'side', 'unit', 'basis', 'quote', 'quoteStart', 'quoteEnd', 'status', 'origin'], {
    id: id26,
    part: en(E.PARTS), op: en(E.OPS), side: en(E.SIDES),
    amount: { type: 'number', exclusiveMinimum: 0, maximum: L.maxInputAmount },
    inputText: str(24),
    valueConfirmed: { type: 'boolean' },
    nm,
    unit: en(E.UNITS), basis: en(E.BASIS), basisResolved: en(['total', 'additional']),
    quote: str(280), quoteStart: int(-1, 2000), quoteEnd: int(-1, 2000),
    remark: str(120),
    unitConfirmed: { type: 'boolean' }, rangeConfirmed: { type: 'boolean' }, partConfirmed: { type: 'boolean' },
    meaningConfirmed: { type: 'boolean' }, allowanceNoticeOk: { type: 'boolean' },
    cancelTargets: arr(str(60), 40),
    extent: str(120), measurementScope: en(E.SCOPES),
    sourceClauseIds: arr(id26, 40),
    status: en(['proposed', 'confirmed', 'edited', 'rejected']),
    origin: en(['device', 'cloud', 'manual', 'unknown']), // unknown: the SDK reply named no side (R40)
  });

const sourceReview = obj('source-review.schema.json', ['noteDigest', 'clauses'], {
  noteDigest: digest,
  clauses: arr(obj(null, ['id', 'start', 'end', 'decision', 'lineIds'], {
    id: id26, start: int(0, 2000), end: int(1, 2000),
    decision: en(['pending', 'work_shown', 'remark']),
    lineIds: arr(id26, 40),
  }), 200),
});

const diff = obj(null, ['id', 'kind', 'key', 'text', 'quote', 'kept'], {
  id: id26,
  kind: en(['extra', 'missing', 'meaning', 'incomplete', 'amount', 'unit']),
  key: str(60), text: str(280), quote: str(280), kept: { type: 'boolean' },
  candidate: { $ref: 'line.schema.json' }, confirmedLineId: id26,
});

const fitting = obj('fitting.schema.json',
  ['schemaVersion', 'id', 'seq', 'noteText', 'readBy', 'status', 'lines', 'remarks', 'dropped', 'removedKeys',
    'asymOk', 'secondReader', 'review', 'createdOn', 'createdAt', 'updatedAt'], {
    schemaVersion: { const: 1 }, id: id26, seq: int(1, 20),
    basedOn: id26, mergedFrom: arr(id26, 20),
    noteText: str(2000),
    readBy: en(['device', 'cloud', 'mixed', 'manual', 'none', 'unknown']),
    readAt: time,
    status: en(['draft', 'confirmed']),
    lines: arr({ $ref: 'line.schema.json' }, 40),
    remarks,
    dropped: arr(obj(null, ['reason', 'quote'], {
      reason: en(['quote_not_in_note', 'bad_shape', 'duplicate']), quote: str(280),
    }), 40),
    removedKeys: arr(str(60), 40),
    asymOk: arr(digest, 60),
    secondReader: obj(null, ['status', 'diffs'], {
      status: en(['off', 'waiting', 'agreed', 'differs', 'failed']),
      model: str(60), at: time, kept: { type: 'boolean' }, sameModel: { type: 'boolean' },
      diffs: arr(diff, 24),
    }),
    review: { $ref: 'source-review.schema.json' },
    createdOn: en(E.PLATFORMS),
    confirmedAt: time, createdAt: time, updatedAt: time,
  });

const snapshot = obj('ticket-print-snapshot.schema.json', ['number', 'garment', 'label', 'dueDate', 'rush', 'shopName'], {
  number: str(4, 4), garment: en(E.GARMENTS), label: str(60), dueDate: date, rush: { type: 'boolean' }, shopName: str(60),
});

const ticket = obj('ticket.schema.json',
  ['schemaVersion', 'id', 'number', 'garment', 'label', 'dueDate', 'rush', 'state', 'fittingCount', 'currentVersion',
    'approvedFittingSeq', 'stale', 'openPins', 'remarks', 'allowances', 'cutChoices', 'createdAt', 'updatedAt', 'createdOn'], {
    schemaVersion: { const: 1 }, id: id26, number: str(4, 4), garment: en(E.GARMENTS), label: str(60), dueDate: date,
    rush: { type: 'boolean' }, state: en(E.TICKET_STATES),
    fittingCount: int(0, 20), currentVersion: int(0, 50), approvedFittingSeq: int(0, 20),
    stale: { type: 'boolean' }, openPins: int(0, 200), remarks,
    allowances: arr(obj(null, ['part', 'side', 'amount', 'unit'], {
      part: en(E.PARTS), side: en(SIDES3), amount: { type: 'number', exclusiveMinimum: 0, maximum: L.maxInputAmount },
      unit: en(['cm', 'in']),
    }), 20),
    cutChoices: arr(obj(null, ['key', 'choice', 'nm', 'instructionDigest'], {
      key: str(60), choice: en(['cut', 'turn_up']), nm, instructionDigest: digest,
    }), 40),
    paidMinor: int(0, 100000000), pickedUpAt: time, customerRef: id26,
    previousTicketId: id26, workVersionId: id26, currentVersionId: id26,
    createdAt: time, updatedAt: time, createdOn: en(E.PLATFORMS),
  });

const version = obj('version.schema.json',
  ['schemaVersion', 'id', 'n', 'fittingId', 'fittingSeq', 'lines', 'remarks', 'currency', 'taxPct', 'rushPct',
    'subtotalMinor', 'rushMinor', 'taxMinor', 'totalMinor', 'secondReader', 'code', 'ticketSnapshot',
    'approvalDigest', 'approvedAt', 'approvedOn'], {
    schemaVersion: { const: 1 }, id: id26, n: int(1, 50), fittingId: id26, basedOnVersion: id26, fittingSeq: int(1, 20),
    lines: arr(obj(null, ['key', 'part', 'side', 'op', 'kind', 'cut', 'priceMinor', 'sentence'], {
      key: str(60), part: en(E.PARTS), side: en(E.SIDES), op: en(E.OPS), kind: en(['change', 'finished', 'job']),
      amount: { type: 'number', exclusiveMinimum: 0, maximum: 1270 }, unit: en(['cm', 'in']), inputText: str(24),
      approx: { type: 'boolean' }, nm, cut: en(['cut', 'turn_up', 'na']),
      priceMinor: int(0, L.maxMinor.line), priceRowId: id26, remark: str(120), sentence: str(240),
      sourceLineId: id26, sourceFittingId: id26, extent: str(120), measurementScope: en(E.SCOPES),
    }), L.versionLines),
    remarks, currency: str(3, 3), taxPct: { type: 'number', minimum: 0, maximum: 30 },
    rushPct: { type: 'number', minimum: 0, maximum: 100 },
    subtotalMinor: int(0, L.maxMinor.subtotal), rushMinor: int(0, L.maxMinor.rush), taxMinor: int(0, L.maxMinor.tax),
    totalMinor: int(0, L.maxMinor.total), customerAgreedAt: time,
    secondReader: en(['off', 'waiting', 'agreed', 'differs', 'failed']),
    code: str(4, 4), ticketSnapshot: { $ref: 'ticket-print-snapshot.schema.json' }, approvalDigest: digest,
    approvedAt: time, approvedOn: en(E.PLATFORMS),
  });

const shop = obj('shop.schema.json',
  ['schemaVersion', 'shopId', 'shopName', 'unit', 'currency', 'taxPct', 'rushPct', 'deviceOnly', 'secondReader',
    'shareUsage', 'printName', 'deleting', 'createdAt', 'updatedAt'], {
    schemaVersion: { const: 1 }, shopId: id26, shopName: str(60), unit: en(['cm', 'in']), currency: str(3, 3),
    taxPct: { type: 'number', minimum: 0, maximum: 30 }, rushPct: { type: 'number', minimum: 0, maximum: 100 },
    deviceOnly: { type: 'boolean' }, secondReader: { type: 'boolean' }, shareUsage: { type: 'boolean' },
    printName: { type: 'boolean' }, deleting: { type: 'boolean' }, createdAt: time, updatedAt: time,
  });

const priceRow = obj('price-row.schema.json',
  ['schemaVersion', 'id', 'label', 'garment', 'part', 'op', 'priceMinor', 'currency', 'chargeScope', 'origin', 'createdAt', 'updatedAt'], {
    schemaVersion: { const: 1 }, id: id26, label: str(60, 1), garment: en(PRICE_GARMENTS), part: en(PRICE_PARTS),
    op: en(E.OPS), priceMinor: int(1, 10000000), currency: str(3, 3), chargeScope: en(E.CHARGE_SCOPES),
    quote: str(280), importId: id26, origin: en(['manual', 'cloud']), createdAt: time, updatedAt: time,
  });

// The kit owns the cloud queue and its record (hybrid-kit web INTERFACE.md, Job). Spec 16.A13 fold: the kit wins.
const job = obj('job.schema.json',
  ['id', 'kind', 'feature', 'status', 'attempts', 'modelIndex', 'quotaHits', 'nextTryAt', 'claimedBy', 'claimUntil',
    'deviceId', 'payload', 'payloadRef', 'bytes', 'lastError', 'result', 'createdAt', 'updatedAt'], {
    id: id26, kind: en(['read_note', 'second_read', 'price_list', 'customer_copy']), feature: str(40),
    status: en(['waiting', 'running', 'waiting_quota', 'done', 'failed', 'removed']),
    attempts: int(0, 50), modelIndex: int(0, 10), quotaHits: int(0, 50),
    nextTryAt: { type: ['integer', 'null'] }, claimedBy: { type: ['string', 'null'], maxLength: 40 },
    claimUntil: { type: ['integer', 'null'] }, deviceId: str(40),
    payload: { type: ['object', 'null'] }, payloadRef: { type: ['string', 'null'], maxLength: 80 },
    bytes: int(0, 200000), lastError: { type: ['string', 'null'], maxLength: 40 },
    result: { type: ['object', 'null'] }, createdAt: { type: 'integer' }, updatedAt: { type: 'integer' },
  });

// The kit's hybrid ledger row (INTERFACE.md, LedgerEntry), one per call or plain code answer.
const ledgerEntry = obj('ledger-entry.schema.json', ['id', 'feature', 'source', 'ok', 'ms', 'bytesUp', 'at'], {
  id: id26, feature: str(40), source: en(['device', 'cloud', 'app']), ok: { type: 'boolean' },
  rejectReason: { type: ['string', 'null'], maxLength: 80 }, failure: { type: ['string', 'null'], maxLength: 40 },
  modelName: { type: ['string', 'null'], maxLength: 60 }, ms: int(0, 3600000), bytesUp: int(0, 200000),
  at: { type: 'integer' },
});

const events = Object.keys(JSON.parse(readFileSync(join(root, 'shared/rules/events.json'), 'utf8'))).filter((k) => !k.startsWith('$'));
const usageCounts = { $schema: S, $id: 'usage-counts.schema.json', type: 'object', additionalProperties: false, required: [], properties: Object.fromEntries(events.map((e) => [e, int(0, 2000000000)])) };
const usage = obj('usage.schema.json', ['schemaVersion', 'month', 'platform', 'counts'], {
  schemaVersion: { const: 1 }, month: str(7, 7), platform: en(['web', 'android', 'ios', 'mixed']),
  counts: { $ref: 'usage-counts.schema.json' },
});

const customer = obj('customer.schema.json', ['id', 'name', 'createdAt', 'updatedAt'], {
  id: id26, name: str(80), phone: str(40), email: str(120), createdAt: time, updatedAt: time,
});

const consent = obj('payload-consent.schema.json', ['id', 'uid', 'feature', 'inputDigest', 'payloadDigest', 'approvedAt', 'revoked'], {
  id: id26, uid: str(128, 1), feature: en(['read_note', 'second_read', 'price_list', 'customer_copy']),
  inputDigest: digest, payloadDigest: digest, approvedAt: time, revoked: { type: 'boolean' },
});

const device = obj('device.schema.json', ['schemaVersion', 'deviceId', 'workspaceId', 'tourDone', 'skipPreview'], {
  schemaVersion: { const: 1 }, deviceId: id26, workspaceId: id26, tourDone: { type: 'boolean' },
  skipPreview: obj(null, ['copy'], { copy: { type: 'boolean' } }),
  consents: arr({ $ref: 'payload-consent.schema.json' }, 200),
  lastPayload: obj(null, ['feature', 'text', 'bytes', 'at'], {
    feature: en(['read', 'second', 'prices', 'copy']), text: str(20000), bytes: int(0, 100000), at: time,
  }),
});

const backup = obj('backup.schema.json', ['schemaVersion', 'app', 'exportedAt', 'includesCustomers', 'shop', 'tickets', 'priceRows', 'customers'], {
  schemaVersion: { const: 1 }, app: { const: 'chalk-ticket' }, exportedAt: time, includesCustomers: { type: 'boolean' },
  shop: { $ref: 'shop.schema.json' },
  tickets: arr(obj(null, ['ticket', 'fittings', 'versions'], {
    ticket: { $ref: 'ticket.schema.json' },
    fittings: arr({ $ref: 'fitting.schema.json' }, 20),
    versions: arr({ $ref: 'version.schema.json' }, 50),
  }), 20000),
  priceRows: arr({ $ref: 'price-row.schema.json' }, 2000),
  customers: arr({ $ref: 'customer.schema.json' }, 20000),
});

const accountDeletion = obj('account-deletion.schema.json', ['schemaVersion', 'state', 'startedAt'], {
  schemaVersion: { const: 1 }, state: en(['deleting', 'deleted']), startedAt: time, finishedAt: time,
});

// Model answers. The wire files hold only words both sides accept (spec 5c); the guard files are strict.
const wireLine = (maxItems) => ({
  type: 'object',
  properties: {
    lines: {
      type: 'array', maxItems,
      items: {
        type: 'object',
        properties: {
          part: { type: 'string', enum: [...E.PARTS] }, op: { type: 'string', enum: [...E.OPS] },
          side: { type: 'string', enum: [...E.SIDES] }, amount: { type: 'number' },
          unit: { type: 'string', enum: [...E.UNITS] }, basis: { type: 'string', enum: [...E.BASIS] },
          quote: { type: 'string' },
        },
        required: ['part', 'op', 'side', 'unit', 'basis', 'quote'],
      },
    },
  },
  required: ['lines'],
});
const readGuard = obj('read.schema.json', ['lines'], {
  lines: arr(obj(null, ['part', 'op', 'side', 'unit', 'basis', 'quote'], {
    part: en(E.PARTS), op: en(E.OPS), side: en(E.SIDES),
    amount: { type: 'number', exclusiveMinimum: 0, maximum: L.maxInputAmount },
    unit: en(E.UNITS), basis: en(E.BASIS), quote: str(280, 1),
  }), 24),
});
const pricesWire = {
  type: 'object',
  properties: {
    rows: {
      type: 'array', maxItems: 60,
      items: {
        type: 'object',
        properties: {
          label: { type: 'string' }, garment: { type: 'string', enum: PRICE_GARMENTS },
          part: { type: 'string', enum: PRICE_PARTS }, op: { type: 'string', enum: [...E.OPS] },
          price: { type: 'number' }, quote: { type: 'string' },
        },
        required: ['label', 'garment', 'part', 'op', 'price', 'quote'],
      },
    },
  },
  required: ['rows'],
};
const pricesGuard = obj('prices.schema.json', ['rows'], {
  rows: arr(obj(null, ['label', 'garment', 'part', 'op', 'price', 'quote'], {
    label: str(120), garment: en(PRICE_GARMENTS), part: en(PRICE_PARTS), op: en(E.OPS),
    price: { type: 'number', exclusiveMinimum: 0, maximum: 100000 }, quote: str(280, 1),
  }), 60),
});
const copyWire = { type: 'object', properties: { sentences: { type: 'array', maxItems: 6, items: { type: 'string' } } }, required: ['sentences'] };
const copyGuard = obj('copy.schema.json', ['sentences'], { sentences: arr(str(240, 1), 6, 1) });

const files = {
  'line.schema.json': line, 'source-review.schema.json': sourceReview, 'fitting.schema.json': fitting,
  'ticket-print-snapshot.schema.json': snapshot, 'ticket.schema.json': ticket, 'version.schema.json': version,
  'shop.schema.json': shop, 'price-row.schema.json': priceRow, 'job.schema.json': job,
  'ledger-entry.schema.json': ledgerEntry, 'usage-counts.schema.json': usageCounts, 'usage.schema.json': usage,
  'customer.schema.json': customer, 'payload-consent.schema.json': consent, 'device.schema.json': device,
  'backup.schema.json': backup, 'account-deletion.schema.json': accountDeletion,
  'ai/read.wire.json': wireLine(4), 'ai/read-whole.wire.json': wireLine(24), 'ai/read.schema.json': readGuard,
  'ai/prices.wire.json': pricesWire, 'ai/prices.schema.json': pricesGuard,
  'ai/copy.wire.json': copyWire, 'ai/copy.schema.json': copyGuard,
};
// $ref inside ai/ points one folder up.
for (const [k, v] of Object.entries(files)) if (k.startsWith('ai/') && v.$id) v.$id = k.slice(3);

const check = process.argv.includes('--check');
let bad = 0;
for (const [rel, schema] of Object.entries(files)) {
  const p = join(root, 'shared/schemas', rel);
  const text = JSON.stringify(schema, null, 2) + '\n';
  if (check) {
    if (!existsSync(p) || readFileSync(p, 'utf8').replace(/\r\n/g, '\n') !== text) { console.log('out of date: ' + rel); bad++; }
  } else {
    mkdirSync(dirname(p), { recursive: true });
    writeFileSync(p, text);
  }
}
if (check && bad) process.exit(1);
console.log(check ? 'schemas up to date' : `wrote ${Object.keys(files).length} schema files`);
