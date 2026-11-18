// Garment map markers (build spec 6k). Pure: no drawing code here. Left and right are the wearer's.
import parts from '../rules/parts.json';
import map from '../garments/anchors.json';

export interface MapLine { id: string; part: string; side: 'left' | 'right' | 'both' | 'none'; red: boolean; carried?: boolean }
export type MarkerKind = 'ink' | 'red' | 'yellow';
export interface Point { x: number; y: number; kind: MarkerKind; lineId: string; part: string }
export interface Markers { drawing: string; points: Point[]; rows: { part: string; kind: MarkerKind; lineId: string }[] }

type XY = { x: number; y: number };
type Anchor = XY | { left: XY; right: XY };
const P = parts.parts as Record<string, { sided: 'never' | 'must' | 'may' }>;
const A = map.anchors as Record<string, Record<string, Anchor>>;
const D = map.drawingFor as Record<string, string | null>;

export function markersFor(garment: string, lines: MapLine[]): Markers {
  const drawing = D[garment] ?? 'tag';
  const anchors = A[drawing] ?? {};
  const out: Markers = { drawing, points: [], rows: [] };
  for (const l of lines) {
    const noSide = P[l.part]?.sided === 'must' && l.side === 'none';
    const kind: MarkerKind = l.red || noSide ? 'red' : l.carried ? 'yellow' : 'ink';
    const a = anchors[l.part];
    if (!a) { out.rows.push({ part: l.part, kind, lineId: l.id }); continue; }
    const push = (p: XY) => out.points.push({ x: p.x, y: p.y, kind, lineId: l.id, part: l.part });
    if ('left' in a) {
      if (l.side === 'left') push(a.left);
      else if (l.side === 'right') push(a.right);
      else { push(a.left); push(a.right); }
    } else push(a);
  }
  return out;
}
