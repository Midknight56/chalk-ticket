// The app's records, as the schemas in shared/schemas define them. Times are ISO strings here; the Firestore
// converter turns the schema's time fields into Timestamps and back (16.A10).
import type { Garment, Line } from '@shared/logic/types';
import type { CutChoice } from '@shared/logic/approve';

export type Platform = 'web' | 'android' | 'ios';
export type TicketState = 'draft' | 'fitted' | 'approved' | 'in_work' | 'ready' | 'picked_up' | 'cancelled';

export interface Shop {
  schemaVersion: 1;
  shopId: string;
  shopName: string;
  unit: 'cm' | 'in';
  currency: string;
  taxPct: number;
  rushPct: number;
  deviceOnly: boolean;
  secondReader: boolean;
  shareUsage: boolean;
  printName: boolean;
  deleting: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface AllowanceRec { part: string; side: 'left' | 'right' | 'none'; amount: number; unit: 'cm' | 'in' }

export interface Ticket {
  schemaVersion: 1;
  id: string;
  number: string;
  garment: Garment;
  label: string;
  dueDate: string;
  rush: boolean;
  state: TicketState;
  fittingCount: number;
  currentVersion: number;
  approvedFittingSeq: number;
  stale: boolean;
  openPins: number;
  remarks: string[];
  allowances: AllowanceRec[];
  cutChoices: CutChoice[];
  paidMinor?: number;
  pickedUpAt?: string;
  customerRef?: string;
  previousTicketId?: string;
  workVersionId?: string;
  currentVersionId?: string;
  createdAt: string;
  updatedAt: string;
  createdOn: Platform;
}

export interface SecondReaderRec {
  status: 'off' | 'waiting' | 'agreed' | 'differs' | 'failed';
  model?: string;
  at?: string;
  kept?: boolean;
  sameModel?: boolean;
  diffs: { id: string; kind: string; key: string; text: string; quote: string; kept: boolean; candidate?: Line; confirmedLineId?: string }[];
}

export interface ClauseRec { id: string; start: number; end: number; decision: 'pending' | 'work_shown' | 'remark'; lineIds: string[] }

export interface FittingRec {
  schemaVersion: 1;
  id: string;
  seq: number;
  basedOn?: string;
  mergedFrom?: string[];
  noteText: string;
  readBy: 'device' | 'cloud' | 'mixed' | 'manual' | 'none' | 'unknown';
  readAt?: string;
  status: 'draft' | 'confirmed';
  lines: Line[];
  remarks: string[];
  dropped: { quote: string; reason: string }[];
  removedKeys: string[];
  asymOk: string[];
  secondReader: SecondReaderRec;
  review: { noteDigest: string; clauses: ClauseRec[] };
  createdOn: Platform;
  confirmedAt?: string;
  createdAt: string;
  updatedAt: string;
}

export interface VersionLine {
  key: string; part: Line['part']; side: Line['side']; op: Line['op']; kind: 'change' | 'finished' | 'job';
  amount?: number; unit?: 'cm' | 'in'; inputText?: string; approx?: boolean; nm?: number;
  cut: 'cut' | 'turn_up' | 'na'; priceMinor: number; priceRowId?: string; remark?: string; sentence: string;
  sourceLineId?: string; sourceFittingId?: string; extent?: string; measurementScope?: Line['measurementScope'];
}

export interface VersionRec {
  schemaVersion: 1;
  id: string;
  n: number;
  fittingId: string;
  basedOnVersion?: string;
  fittingSeq: number;
  lines: VersionLine[];
  remarks: string[];
  currency: string;
  taxPct: number;
  rushPct: number;
  subtotalMinor: number;
  rushMinor: number;
  taxMinor: number;
  totalMinor: number;
  customerAgreedAt?: string;
  secondReader: SecondReaderRec['status'];
  code: string;
  ticketSnapshot: { number: string; garment: Garment; label: string; dueDate: string; rush: boolean; shopName: string };
  approvalDigest: string;
  approvedAt: string;
  approvedOn: Platform;
}

export interface PriceRow {
  schemaVersion: 1;
  id: string;
  label: string;
  garment: Garment | 'any';
  part: string;
  op: string;
  priceMinor: number;
  currency: string;
  chargeScope: 'each_side' | 'both' | 'whole_garment';
  quote?: string;
  importId?: string;
  origin: 'manual' | 'cloud';
  createdAt: string;
  updatedAt: string;
}

/** Stays on this device only (4g). */
export interface Customer { id: string; name: string; phone?: string; email?: string; createdAt: string; updatedAt: string }
