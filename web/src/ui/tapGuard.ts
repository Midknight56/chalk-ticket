// On a phone the bottom bar (.nav) hides while a text field has focus (theme.css, R-44). Pressing a button would blur
// the field first, the bar would come back under the finger, and the tap would land on the bar instead of the button.
// So on a phone, pressing a button keeps the field's focus until the tap is done, then lets it go, as a tap would.
// The same guard as the hybrid kit's shell ui/tapGuard.ts, fitted to this app: it acts only while the bar is hidden,
// which theme.css does on a phone with a field in use. Checked by the kit's tools/gates/tap_keyboard_gate.mjs.

const field = 'textarea, input:not([type=checkbox], [type=radio], [type=range], [type=file], [type=button], [type=submit])';

export function keepFieldFocus(event: Event) {
  const bar = document.querySelector('.nav');
  if (!bar || getComputedStyle(bar).display !== 'none') return;
  const target = event.target instanceof Element ? event.target : null;
  if (!target?.closest('button, [role=button]') || target.closest('.nav')) return;
  const held = document.activeElement;
  if (!(held instanceof HTMLElement) || !held.matches(field)) return;
  event.preventDefault();
  // After the click has run, focus moves to the pressed button, as a tap would, unless the app moved it on purpose.
  // (A bare blur would leave focus on the page body, outside an open sheet.)
  const pressed = target.closest<HTMLElement>('button, [role=button]');
  const release = () => setTimeout(() => {
    if (document.activeElement !== held) return;
    if (pressed?.isConnected) pressed.focus({ preventScroll: true });
    // If the button cannot take focus (the click removed it or turned it off), the field still lets go, except inside an
    // open sheet, which covers the bar.
    if (document.activeElement === held && !held.closest('[role=dialog], [role=alertdialog]')) held.blur();
  }, 0);
  document.addEventListener('pointerup', release, { capture: true, once: true });
  document.addEventListener('pointercancel', release, { capture: true, once: true });
}

if (typeof document !== 'undefined') document.addEventListener('pointerdown', keepFieldFocus, true);
