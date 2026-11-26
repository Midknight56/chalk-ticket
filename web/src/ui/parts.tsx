// Shared screen parts: top bar with the ruler strip, chips, pins, sheets, fields, the garment drawings.
import { useFitWord } from './fit';
import type { ComponentChildren, JSX, SelectHTMLAttributes } from 'preact';
import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'preact/hooks';
import { createPortal } from 'preact/compat';
import { useApp } from '../app/app';
import { t } from '../strings';
import { markersFor, type MapLine } from '@shared/logic/garmentMap';
import anchors from '@shared/garments/anchors.json';
import { money } from './format';
import { Icon } from './Icon';
import { waitMessageKey } from './waitMessage';

const svgs = import.meta.glob('../../../shared/garments/*.svg', { eager: true, query: '?raw', import: 'default' }) as Record<string, string>;
const SVG: Record<string, string> = Object.fromEntries(Object.entries(svgs).map(([p, v]) => [p.replace(/^.*\/(\w+)\.svg$/, '$1'), v]));
const inner = (name: string) => (SVG[name] ?? SVG.tag).replace(/^[\s\S]*?<g /, '<g ').replace(/<\/svg>\s*$/, '');

/** The ruler strip: a tick every 8 px, a longer one each fifth, a number each tenth (11b). */
export function Ruler() {
  const ticks: JSX.Element[] = [];
  for (let i = 0; i <= 300; i++) {
    const x = i * 8;
    const h = i % 10 === 0 ? 9 : i % 5 === 0 ? 7 : 4;
    ticks.push(<line key={i} x1={x + 0.5} x2={x + 0.5} y1={0} y2={h} stroke="currentColor" stroke-width="1" />);
    if (i % 10 === 0 && i) ticks.push(<text key={`n${i}`} x={x + 2} y={13} font-size="5" fill="currentColor" font-family="IBM Plex Mono">{i / 10}</text>);
  }
  return <svg class="ruler" aria-hidden="true" preserveAspectRatio="xMinYMin slice" viewBox="0 0 2400 14">{ticks}</svg>;
}

export function SyncChip() {
  const a = useApp();
  const s = a.sync.value;
  const waitingKey = s.kind === 'waiting' ? waitMessageKey(a, 'chip.sync.pending', 'chip.sync.waiting') : undefined;
  return <SyncChipView s={s} waitingKey={waitingKey} />;
}

export function SyncChipView({ s, waitingKey = 'chip.sync.pending' }: { s: import('../app/app').SyncChip; waitingKey?: string }) {
  const text = s.kind === 'allSaved' ? t('chip.sync.allSaved') : s.kind === 'waiting' ? t(waitingKey, { n: s.n })
    : t('chip.sync.notYet'); // busy: the band above the screen says why (spec line 4053)
  return <span class="chip" data-testid="sync-chip">{text}</span>;
}

export function ModelChip() {
  const { gate, model, go } = useApp();
  const state = gate.value;
  const m = model.value;
  const text = state.kind === 'error' && state.reason === 'check_failed' ? t('chip.model.checkFailed')
    : m.kind === 'ready' ? t('chip.model.ready') : m.kind === 'downloading'
    ? (m.pct === undefined ? t('chip.model.downloadingNoPct') : t('chip.model.downloading', { pct: m.pct }))
    : m.kind === 'cloudOnly' ? t('chip.model.cloudOnly') : m.kind === 'deviceOnly' ? t('chip.model.deviceOnly') : t('chip.model.none');
  return <button type="button" class={`chip ${m.kind === 'ready' ? 'device' : m.kind === 'cloudOnly' ? 'cloud' : ''}`} data-testid="model-chip" onClick={() => go('/model')}>{text}</button>;
}

/**
 * R-44 (spec 4173): with the largest text on a small phone the top bar can fill half the screen, and a sticky bar then
 * covers what the page scrolls to. A bar higher than a quarter of the screen scrolls away with the page instead.
 */
export function useTopFit() {
  const stop = useRef<(() => void) | null>(null);
  // A callback ref: Preact calls it with the bar when it shows and with null when it goes (a screen may swap its bar).
  return useCallback((el: HTMLElement | null) => {
    stop.current?.();
    stop.current = null;
    if (!el || typeof ResizeObserver === 'undefined') return;
    const root = document.documentElement;
    const fit = () => {
      const screenH = window.visualViewport?.height ?? window.innerHeight;
      const height = el.getBoundingClientRect().height;
      el.classList.toggle('top-loose', height > screenH / 4);
      root.style.setProperty('--top-height', `${Math.ceil(height)}px`);
    };
    const ro = new ResizeObserver(fit);
    ro.observe(el);
    window.addEventListener('resize', fit);
    window.visualViewport?.addEventListener('resize', fit);
    fit();
    stop.current = () => {
      ro.disconnect();
      window.removeEventListener('resize', fit);
      window.visualViewport?.removeEventListener('resize', fit);
      root.style.removeProperty('--top-height');
    };
  }, []);
}

/** A pinned bar higher than a third of the screen (large text) scrolls with the page, so it never covers what the page scrolls to. */
export function useBarFit() {
  const stop = useRef<(() => void) | null>(null);
  return useCallback((el: HTMLElement | null) => {
    stop.current?.();
    stop.current = null;
    if (!el || typeof ResizeObserver === 'undefined') return;
    const fit = () => {
      const screenH = window.visualViewport?.height ?? window.innerHeight;
      el.classList.toggle('bar-loose', el.getBoundingClientRect().height > screenH / 3);
    };
    const ro = new ResizeObserver(fit);
    ro.observe(el);
    window.addEventListener('resize', fit);
    fit();
    stop.current = () => { ro.disconnect(); window.removeEventListener('resize', fit); };
  }, []);
}

export function TopBar({ title, back, onBack, children }: { title: string; back?: string | true; onBack?: () => void; children?: ComponentChildren }) {
  const a = useApp();
  const top = useTopFit();
  const fitTitle = useFitWord<HTMLHeadingElement>();
  return (
    <header class="top" ref={top}>
      <div class="top-row">
        {(back || onBack) && <button type="button" class="back" onClick={onBack ?? (() => a.back(back === true ? undefined : back))}><Icon name="arrow_back" />{t('common.back')}</button>}
        <h1 ref={fitTitle}>{title}</h1>
        {children}
        <div class="top-chips"><SyncChip /><ModelChip /></div>
      </div>
      <Ruler />
    </header>
  );
}

export function SourceChip({ by }: { by: 'device' | 'cloud' | 'manual' | 'unknown' }) {
  return <span class={`chip ${by === 'device' ? 'device' : by === 'cloud' ? 'cloud' : ''}`}>{t(`chip.source.${by}`)}</span>;
}

/** A pin: a round head and a point, red or blue (11c). */
export function PinIcon({ colour, size = 20 }: { colour: 'red' | 'blue'; size?: number }) {
  return (
    <svg width={size} height={size} viewBox="0 0 20 20" aria-hidden="true" class={`pin pin-${colour}`}>
      <circle cx="10" cy="7" r="5.5" fill="currentColor" />
      <path d="M10 12 L10 19" stroke="currentColor" stroke-width="2" stroke-linecap="round" />
    </svg>
  );
}

// Open sheets, bottom to top. Each sheet renders in its own layer on <body>; everything under the top layer
// (the app and any lower sheet) is inert, so it cannot be clicked or tabbed to while a sheet is open.
const layers: HTMLElement[] = [];
function setInert() {
  const app = document.getElementById('app');
  const all = [app, ...layers].filter(Boolean) as HTMLElement[];
  all.forEach((el, i) => { if (i < all.length - 1) el.setAttribute('inert', ''); else el.removeAttribute('inert'); });
}

export function Sheet({ title, onClose, children }: { title: string; onClose: () => void; children: ComponentChildren }) {
  const ref = useRef<HTMLDivElement>(null);
  // The sheet's title keeps its longest word whole (a customer's name can be one long word).
  const fitTitle = useFitWord<HTMLHeadingElement>();
  const [layer] = useState(() => { const d = document.createElement('div'); d.className = 'layer'; return d; });
  useLayoutEffect(() => {
    // Keep the opener before the layers below go inert (inert takes focus off it); focus goes back to it on close,
    // after the layer below is live again.
    const prev = document.activeElement as HTMLElement | null;
    document.body.appendChild(layer);
    layers.push(layer);
    setInert();
    return () => { layers.splice(layers.indexOf(layer), 1); layer.remove(); setInert(); if (prev?.isConnected) prev.focus(); };
  }, []);
  useEffect(() => {
    // The first control takes the focus when it shows as the sheet opens. A long sheet keeps its top instead and takes
    // the focus itself, so the title and the words are read before the buttons under them.
    const box = ref.current;
    const first = box?.querySelector<HTMLElement>('input,select,textarea,button');
    if (box && first && first.getBoundingClientRect().bottom <= Math.min(window.innerHeight, box.getBoundingClientRect().bottom)) first.focus();
    else box?.focus({ preventScroll: true });
    const key = (e: KeyboardEvent) => { if (e.key === 'Escape' && layers[layers.length - 1] === layer) onClose(); };
    window.addEventListener('keydown', key);
    return () => { window.removeEventListener('keydown', key); };
  }, []);
  return createPortal(
    <div class="scrim" onClick={(e) => { if (e.target === e.currentTarget) onClose(); }}>
      <div class="sheet" role="dialog" aria-modal="true" aria-label={title} ref={ref} tabIndex={-1}>
        <div class="sheet-body">
          <h2 ref={fitTitle}>{title}</h2>
          {children}
        </div>
      </div>
    </div>,
    layer,
  );
}

/** A Yes / No question. */
export function Ask({ text, onYes, onNo, onClose, yes = t('common.yes'), no = t('common.no') }: { text: string; onYes: () => void; onNo: () => void; onClose?: () => void; yes?: string; no?: string }) {
  return (
    <Sheet title={text} onClose={onClose ?? onNo}>
      <div class="row end">
        <button type="button" class="btn" onClick={onNo}>{no}</button>
        <button type="button" class="btn main" onClick={onYes}>{yes}</button>
      </div>
    </Sheet>
  );
}

export function Switch({ label, checked, onChange, disabled, help }: { label: string; checked: boolean; onChange: (v: boolean) => void; disabled?: boolean; help?: string }) {
  return (
    <label class="switch">
      <span class="stack hair"><span>{label}</span>{help && <span class="help">{help}</span>}</span>
      <input type="checkbox" role="switch" checked={checked} disabled={disabled} onChange={(e) => onChange((e.target as HTMLInputElement).checked)} />
    </label>
  );
}

/** A garment's small drawing, for cards and tiles. */
export function GarmentIcon({ garment, class: cls = 'garment-icon' }: { garment: string; class?: string }) {
  const d = (anchors.drawingFor as Record<string, string | null>)[garment] ?? 'tag';
  return <svg class={cls} viewBox="0 0 200 320" aria-hidden="true" dangerouslySetInnerHTML={{ __html: inner(d) }} />;
}

/** The garment map: the drawing with a marker at each part that has a line (6k). */
export function GarmentMap({ garment, lines, onPick }: { garment: string; lines: MapLine[]; onPick?: (lineId: string) => void }) {
  const m = markersFor(garment, lines);
  const fill = (k: string) => (k === 'red' ? 'var(--red)' : k === 'yellow' ? 'var(--main)' : 'var(--ink)');
  return (
    <div class="stack center">
      <svg class="map" viewBox="0 0 200 320" role="img" aria-label={t(`garment.${garment}`)} data-testid="garment-map">
        <g dangerouslySetInnerHTML={{ __html: inner(m.drawing) }} />
        <text x="186" y="18" font-size="14" text-anchor="middle" fill="currentColor" font-family="Hanken Grotesk" font-weight="600">L</text>
        <text x="14" y="18" font-size="14" text-anchor="middle" fill="currentColor" font-family="Hanken Grotesk" font-weight="600">R</text>
        {m.points.map((p, i) => (
          p.kind === 'red'
            ? <g key={i} transform={`translate(${p.x - 10} ${p.y - 16})`} class="clickable" onClick={() => onPick?.(p.lineId)}><circle cx="10" cy="7" r="6" fill="var(--red)" /><path d="M10 12 L10 19" stroke="var(--red)" stroke-width="2.5" /></g>
            : <circle key={i} cx={p.x} cy={p.y} r="6" fill={fill(p.kind)} stroke="var(--card)" stroke-width="1.5" class="clickable" onClick={() => onPick?.(p.lineId)} />
        ))}
      </svg>
      {m.rows.length > 0 && <div class="chips">{m.rows.map((r, i) => <span key={i} class={`chip ${r.kind === 'red' ? 'red' : ''}`}>{r.part.replace('_', ' ')}</span>)}</div>}
    </div>
  );
}

/** Saves after a short pause in typing. */
export function useDebounced(fn: () => void, deps: unknown[], ms = 600) {
  const [, force] = useState(0);
  useEffect(() => { const h = setTimeout(() => { fn(); force((x) => x + 1); }, ms); return () => clearTimeout(h); }, deps);
}

export function Empty({ children }: { children: ComponentChildren }) {
  return <div class="empty card">{children}</div>;
}

// Design batch (DESIGN-BRIEF-MOBBIN 18 Nov): layout patterns only; the words, colours and fonts are the spec's.

/** The ticket state as a coloured pill. Each group has its own palette pair; nothing is grey. */
const PILL: Record<string, string> = {
  draft: 'todo', read: 'todo', fitted: 'todo', approved: 'agreed', in_work: 'agreed', ready: 'ready', picked_up: 'ready', cancelled: 'stopped',
};
/** Each state has an icon beside its word, so colour is never the only sign. */
const PILL_ICON: Record<string, string> = { draft: 'edit', fitted: 'arrow_forward', approved: 'done_all', ready: 'check' };
export function StatusPill({ state }: { state: string }) {
  const icon = PILL_ICON[state];
  return <span class={`pill pill-${state} pill-${PILL[state] ?? 'todo'}`}>{icon && <Icon name={icon} />}{t(`state.${state}`)}</span>;
}

/** Price rows: label left, amount right, then a ruled bold total row. Amounts are minor units. */
export function PriceRows({ rows, total, currency }: { rows: [string, number][]; total: [string, number]; currency: string }) {
  return (
    <table class="price-rows">
      <tbody>
        {rows.map(([label, minor]) => <tr key={label}><td>{label}</td><td class="amt">{money(minor, currency)}</td></tr>)}
        <tr class="total"><td>{total[0]}</td><td class="amt">{money(total[1], currency)}</td></tr>
      </tbody>
    </table>
  );
}

/** The screen's main action: full width, held at the bottom above the nav bar and the safe area. */
export function BottomBar({ children }: { children: ComponentChildren }) {
  const fit = useBarFit();
  // data-task: a task screen drops the tab bar (theme.css); its next step is pinned here instead.
  return <div class="bottom-bar no-print" data-task ref={fit}>{children}</div>;
}

/** A list card: icon, title, meta lines; the amount top right with the status under it. */
export function ListCard({ icon, title, lines, amount, status, onOpen, testId }: {
  icon: ComponentChildren; title: ComponentChildren; lines: ComponentChildren; amount?: string; status: ComponentChildren; onOpen: () => void; testId?: string;
}) {
  return (
    <button type="button" class="card click list-card slide-in" data-testid={testId} onClick={onOpen}>
      <span class="list-icon">{icon}</span>
      <span class="stack hair grow list-main">
        <span class="row snug">{title}</span>
        {lines}
      </span>
      <span class="stack snug end list-side">
        {amount !== undefined && <span class="list-amount mono" data-testid="card-amount">{amount}</span>}
        {status}
      </span>
    </button>
  );
}

/** The chosen words of the drop down beside it, shown in full when its box is too narrow for them (a native list never
 *  wraps). Hidden while they fit. */
function WholeChoice() {
  const own = useRef<HTMLSpanElement>(null);
  const [cut, setCut] = useState('');
  const select = () => own.current?.parentElement?.querySelector('select') ?? null;
  const fit = () => {
    const el = select();
    const ctx = el && document.createElement('canvas').getContext('2d');
    if (!el || !ctx) return;
    const cs = getComputedStyle(el);
    const words = el.selectedOptions[0]?.text.trim() ?? '';
    ctx.font = `${cs.fontWeight} ${cs.fontSize} ${cs.fontFamily}`;
    const room = el.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight);
    setCut(room > 0 && ctx.measureText(words).width > room + 1 ? words : '');
  };
  // After every draw (the choice or its list may have changed), and whenever the box or the text size changes.
  useLayoutEffect(fit);
  useEffect(() => {
    const el = select();
    if (!el) return;
    const ro = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(fit);
    ro?.observe(el);
    el.addEventListener('change', fit);
    window.addEventListener('resize', fit);
    void document.fonts?.ready.then(fit);
    return () => { ro?.disconnect(); el.removeEventListener('change', fit); window.removeEventListener('resize', fit); };
  }, []);
  return <span ref={own} class="select-whole" aria-hidden="true" hidden={!cut} {...(cut ? { 'data-select-whole': true } : {})}>{cut}</span>;
}

/** A select with the kit's down arrow in place of the browser's; it takes every attribute a select takes. A choice too
 *  long for the box shows in full under it, at the person's own text size. */
export function Select({ children, ...props }: SelectHTMLAttributes<HTMLSelectElement>) {
  return <span class="select-wrap"><select {...props}>{children}</select><Icon name="keyboard_arrow_down" /><WholeChoice /></span>;
}
