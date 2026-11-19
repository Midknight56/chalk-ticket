// Record shapes shared by the logic (they match shared/schemas). Optional fields are left out, never null.
import enums from '../rules/enums.json';

export type Part = (typeof enums.PARTS)[number];
export type Op = (typeof enums.OPS)[number];
export type Garment = (typeof enums.GARMENTS)[number];
export type Side = 'left' | 'right' | 'both' | 'none';
export type KeySide = 'left' | 'right' | 'none';
export type LineUnit = 'cm' | 'in' | 'none';
export type Basis = 'total' | 'additional' | 'finished' | 'same_as_before' | 'unstated';
export type Family = 'LENGTH' | 'WIDTH' | 'TAPER' | 'JOB' | 'NONE';
export type Scope = 'total_reduction' | 'each_seam' | 'each_side';

export interface Line {
  id: string;
  part: Part; op: Op; side: Side;
  amount?: number; inputText?: string; valueConfirmed?: boolean; nm?: number;
  unit: LineUnit; basis: Basis; basisResolved?: 'total' | 'additional';
  quote: string; quoteStart: number; quoteEnd: number;
  remark?: string;
  unitConfirmed?: boolean; rangeConfirmed?: boolean; partConfirmed?: boolean; meaningConfirmed?: boolean;
  allowanceNoticeOk?: boolean;
  cancelTargets?: string[];
  extent?: string; measurementScope?: Scope;
  sourceClauseIds?: string[];
  status: 'proposed' | 'confirmed' | 'edited' | 'rejected';
  origin: 'device' | 'cloud' | 'manual' | 'unknown'; // unknown: the SDK reply named no side (R40)
}

export interface Clause { id: string; start: number; end: number }
export interface ClauseReview extends Clause { decision: 'pending' | 'work_shown' | 'remark'; lineIds: string[] }

export interface Fitting {
  id: string; seq: number; status: 'draft' | 'confirmed';
  noteText: string;
  lines: Line[];
  remarks: string[];
  removedKeys: string[];
  asymOk: string[];
  review?: { noteDigest: string; clauses: ClauseReview[] };
}

export interface Allowance { part: Part; side: 'left' | 'right' | 'none'; amount: number; unit: 'cm' | 'in' }
