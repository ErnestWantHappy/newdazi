export function clamp01(v) { return Math.min(1, Math.max(0, v)); }
export function easeOutCubic(t) { const x = clamp01(t); return 1 - Math.pow(1 - x, 3); }
export function easeInOutCubic(t) { const x = clamp01(t); return x < 0.5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2; }

export function showMinimalCaption(hud, localT, startT, endT, mainText, statText = '') {
  if (localT < startT || localT > endT) {
    hud.innerHTML = '';
    return;
  }
  const inP = easeOutCubic((localT - startT) / 0.75);
  const outP = clamp01((endT - localT) / 0.65);
  const alpha = Math.min(inP, outP);
  const dy = (1 - inP) * 1.1;
  hud.innerHTML = `
    <div class="minimal-caption" style="opacity:${alpha.toFixed(4)}; transform:translate(-50%, ${dy.toFixed(2)}vh)">
      <div class="line-main">${mainText}</div>
      ${statText ? `<div class="line-stat">${statText}</div>` : ''}
    </div>
  `;
}
