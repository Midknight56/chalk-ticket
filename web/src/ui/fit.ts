// A ticket number is one word and never breaks: when it is wider than its box (the paper at 320 px with the largest
// text), its size goes down until it fits. A callback ref: Preact calls it with the element when it shows, null when it goes.
import { useCallback, useRef } from 'preact/hooks';

export function useFitWord<T extends HTMLElement>() {
  const stop = useRef<(() => void) | null>(null);
  return useCallback((el: T | null) => {
    stop.current?.();
    stop.current = null;
    if (!el) return;
    const ctx = document.createElement('canvas').getContext('2d');
    const fit = () => {
      if (!ctx) return;
      const cs = getComputedStyle(el);
      const size = parseFloat(cs.fontSize);
      ctx.font = `${cs.fontWeight} ${size}px ${cs.fontFamily}`;
      // Letter spacing reads "normal" when none is set: that is 0, not a number that spoils the sum.
      const spacing = parseFloat(cs.letterSpacing) || 0;
      const word = Math.max(0, ...(el.textContent ?? '').split(/\s+/).map((w) => ctx.measureText(w).width + spacing * w.length));
      const room = el.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight);
      if (word > room && room > 0) el.style.setProperty('font-size', `${Math.floor(size * room / word * 0.98)}px`, 'important');
    };
    // A larger text size changes the box's height, which is what the observer sees.
    const ro = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(fit);
    ro?.observe(el);
    window.addEventListener('resize', fit);
    fit();
    stop.current = () => { ro?.disconnect(); window.removeEventListener('resize', fit); };
  }, []);
}

/** A one line box's hint stays whole: when it is wider than the box, the hint (never the typed words) is drawn smaller. */
export function useFitHint() {
  const stop = useRef<(() => void) | null>(null);
  return useCallback((el: HTMLInputElement | null) => {
    stop.current?.();
    stop.current = null;
    if (!el) return;
    const ctx = document.createElement('canvas').getContext('2d');
    const fit = () => {
      if (!ctx) return;
      const cs = getComputedStyle(el);
      const size = parseFloat(cs.fontSize);
      ctx.font = `${cs.fontWeight} ${size}px ${cs.fontFamily}`;
      const wide = ctx.measureText(el.placeholder).width + (parseFloat(cs.letterSpacing) || 0) * el.placeholder.length;
      const room = el.clientWidth - parseFloat(cs.paddingLeft) - parseFloat(cs.paddingRight);
      if (wide > room && room > 0) el.style.setProperty('--hint-size', `${Math.floor(size * room / wide * 0.97)}px`);
      else el.style.removeProperty('--hint-size');
    };
    // A larger text size changes the box's height, which is what the observer sees. The font's own load changes widths.
    const ro = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(fit);
    ro?.observe(el);
    window.addEventListener('resize', fit);
    void document.fonts?.ready.then(fit);
    fit();
    stop.current = () => { ro?.disconnect(); window.removeEventListener('resize', fit); };
  }, []);
}

/** A table wider than its box (the largest text) stacks: a block for each line, each value under its column's words
 *  (the td's data-head), so no column sits off the side. A callback ref for the box around the table. */
export function useStackTable() {
  const stop = useRef<(() => void) | null>(null);
  return useCallback((el: HTMLDivElement | null) => {
    stop.current?.();
    stop.current = null;
    if (!el) return;
    const fit = () => {
      el.classList.remove('stacked');
      if (el.scrollWidth > el.clientWidth + 1) el.classList.add('stacked');
    };
    const ro = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(fit);
    ro?.observe(el);
    const table = el.querySelector('table');
    if (table) ro?.observe(table);
    window.addEventListener('resize', fit);
    fit();
    stop.current = () => { ro?.disconnect(); window.removeEventListener('resize', fit); };
  }, []);
}
