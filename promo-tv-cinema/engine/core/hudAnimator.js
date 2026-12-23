/**
 * 电影级 HUD 字幕缓入缓出动效控制器
 * 所有动画均由 localT 确定性驱动，杜绝切镜闪烁与文字硬跳
 */
export function clamp01(v) {
  return Math.min(1, Math.max(0, v));
}

export function easeOutCubic(t) {
  const x = clamp01(t);
  return 1 - Math.pow(1 - x, 3);
}

export function easeInOutCubic(t) {
  const x = clamp01(t);
  return x < 0.5 ? 4 * x * x * x : 1 - Math.pow(-2 * x + 2, 3) / 2;
}

export function animateHUD(hud, localT, shotDuration, { fadeOut = true } = {}) {
  const inP = easeOutCubic((localT - 0.15) / 0.85);
  const outP = fadeOut ? clamp01((shotDuration - localT) / 0.55) : 1.0;
  const alpha = Math.min(inP, outP);

  const eyebrow = hud.querySelector('.eyebrow');
  const title = hud.querySelector('.hero-title');
  const sub = hud.querySelector('.hero-sub');
  const badge = hud.querySelector('.demo-badge');

  if (eyebrow) {
    const eIn = easeOutCubic((localT - 0.1) / 0.65);
    const a = Math.min(eIn, outP);
    eyebrow.style.opacity = a.toFixed(4);
    eyebrow.style.transform = `translate3d(0, ${((1 - eIn) * 10).toFixed(2)}px, 0)`;
  }
  if (title) {
    const tIn = easeOutCubic((localT - 0.25) / 0.85);
    const a = Math.min(tIn, outP);
    title.style.opacity = a.toFixed(4);
    title.style.transform = `translate3d(0, ${((1 - tIn) * 16).toFixed(2)}px, 0)`;
  }
  if (sub) {
    const sIn = easeOutCubic((localT - 0.55) / 0.85);
    const a = Math.min(sIn, outP);
    sub.style.opacity = a.toFixed(4);
    sub.style.transform = `translate3d(0, ${((1 - sIn) * 12).toFixed(2)}px, 0)`;
  }
  if (badge) {
    badge.style.opacity = alpha.toFixed(4);
  }
}
