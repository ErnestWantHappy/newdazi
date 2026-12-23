// engine.js — shared helpers and procedural drawing for the promo film.
// Everything here is a pure function of time so frames can be rendered in any order.
(function () {
  'use strict';
  const W = 1920, H = 1080;

  const clamp = (x, a = 0, b = 1) => Math.min(b, Math.max(a, x));
  const lerp = (a, b, k) => a + (b - a) * k;
  const prog = (t, t0, d) => clamp((t - t0) / d);
  const E = {
    lin: k => k,
    in: k => k * k * k,
    out: k => 1 - Math.pow(1 - k, 3),
    out5: k => 1 - Math.pow(1 - k, 5),
    inOut: k => (k < 0.5 ? 4 * k * k * k : 1 - Math.pow(-2 * k + 2, 3) / 2),
    sine: k => 0.5 - 0.5 * Math.cos(Math.PI * k),
  };
  // Deterministic pseudo-random number in [0, 1) from an index and a salt.
  const rnd = (i, salt = 0) => {
    const x = Math.sin(i * 127.1 + salt * 311.7) * 43758.5453;
    return x - Math.floor(x);
  };
  const rgba = (c, a) => `rgba(${c[0]},${c[1]},${c[2]},${clamp(a).toFixed(3)})`;
  const fmt = n => Math.round(n).toLocaleString('en-US');

  function el(tag, cls, parent, html) {
    const node = document.createElement(tag);
    if (cls) node.className = cls;
    if (html !== undefined) node.innerHTML = html;
    if (parent) parent.appendChild(node);
    return node;
  }

  // Apply transform / opacity / blur in one call.
  function css(node, o) {
    const parts = [];
    if (o.x !== undefined || o.y !== undefined || o.z !== undefined) {
      parts.push(`translate3d(${(o.x || 0).toFixed(2)}px,${(o.y || 0).toFixed(2)}px,${(o.z || 0).toFixed(2)}px)`);
    }
    if (o.rx || o.ry || o.rz) {
      parts.push(`rotateX(${(o.rx || 0).toFixed(3)}deg) rotateY(${(o.ry || 0).toFixed(3)}deg) rotateZ(${(o.rz || 0).toFixed(3)}deg)`);
    }
    if (o.s !== undefined || o.sx !== undefined || o.sy !== undefined) {
      parts.push(`scale(${(o.sx ?? o.s ?? 1).toFixed(4)},${(o.sy ?? o.s ?? 1).toFixed(4)})`);
    }
    node.style.transform = parts.join(' ');
    if (o.o !== undefined) node.style.opacity = clamp(o.o).toFixed(4);
    if (o.blur !== undefined) node.style.filter = o.blur > 0.05 ? `blur(${o.blur.toFixed(2)}px)` : 'none';
  }

  // Caption with per-character reveal. opt: { text, x, y, size, align, t0, t1, sub, rule, colors }
  class Caption {
    constructor(parent, opt) {
      this.opt = opt;
      const box = el('div', 'cap ' + (opt.align || 'center'), parent);
      box.style.left = opt.x + 'px';
      box.style.top = opt.y + 'px';
      box.style.fontSize = (opt.size || 54) + 'px';
      if (opt.rule) this.rule = el('div', 'cap-rule', box);
      this.line = el('div', 'cap-line', box);
      this.chars = [...opt.text].map(ch => {
        const span = el('span', 'ch' + (ch === ' ' ? ' sp' : '') + (opt.colors && opt.colors[ch] ? ' ' + opt.colors[ch] : ''), this.line);
        span.textContent = ch === ' ' ? ' ' : ch;
        return span;
      });
      if (opt.sub) {
        this.sub = el('div', 'cap-sub', box);
        this.sub.textContent = opt.sub;
      }
    }
    render(t) {
      const o = this.opt;
      const stagger = o.stagger ?? 0.05;
      const out = E.inOut(prog(t, o.t1, o.hold ?? 0.6));
      const inn = t - o.t0;
      this.chars.forEach((span, i) => {
        const k = E.out(clamp((inn - i * stagger) / 0.75));
        span.style.opacity = (k * (1 - out)).toFixed(4);
        span.style.transform = `translateY(${((1 - k) * 16).toFixed(2)}px)`;
        span.style.filter = k < 1 ? `blur(${((1 - k) * 7).toFixed(2)}px)` : 'none';
      });
      if (this.sub) {
        const k = E.out(clamp((inn - 0.6) / 0.9));
        this.sub.style.opacity = (k * (1 - out) * 0.9).toFixed(4);
        this.sub.style.letterSpacing = (0.32 + 0.14 * (1 - k)).toFixed(3) + 'em';
      }
      if (this.rule) {
        const k = E.out(clamp((inn - 0.2) / 0.9));
        this.rule.style.opacity = (k * (1 - out)).toFixed(4);
        this.rule.style.transform = `scaleX(${k.toFixed(4)})`;
      }
    }
  }

  function fillBg(ctx, top, bottom) {
    const g = ctx.createLinearGradient(0, 0, 0, H);
    g.addColorStop(0, top);
    g.addColorStop(1, bottom);
    ctx.fillStyle = g;
    ctx.fillRect(0, 0, W, H);
  }

  function softLight(ctx, x, y, r, color, a) {
    const g = ctx.createRadialGradient(x, y, 0, x, y, r);
    g.addColorStop(0, rgba(color, a));
    g.addColorStop(1, rgba(color, 0));
    ctx.save();
    ctx.globalCompositeOperation = 'lighter';
    ctx.fillStyle = g;
    ctx.fillRect(x - r, y - r, 2 * r, 2 * r);
    ctx.restore();
  }

  function vignette(ctx, strength = 0.7) {
    const g = ctx.createRadialGradient(W / 2, H / 2, H * 0.32, W / 2, H / 2, H * 1.05);
    g.addColorStop(0, 'rgba(0,0,0,0)');
    g.addColorStop(1, `rgba(0,0,0,${strength})`);
    ctx.fillStyle = g;
    ctx.fillRect(0, 0, W, H);
  }

  // Floating dust motes; brightness twinkles slowly. area = [x0, y0, x1, y1].
  function drawDust(ctx, t, o = {}) {
    const n = o.n ?? 180, seed = o.seed ?? 1, color = o.color ?? [255, 236, 200];
    const alpha = o.alpha ?? 0.5, area = o.area ?? [0, 0, W, H], size = o.size ?? 1.6, drift = o.drift ?? 1;
    ctx.save();
    ctx.globalCompositeOperation = 'lighter';
    for (let i = 0; i < n; i++) {
      const sp = 0.2 + rnd(i, seed + 2) * 0.8;
      const bx = area[0] + rnd(i, seed) * (area[2] - area[0]);
      const by = area[1] + rnd(i, seed + 1) * (area[3] - area[1]);
      const x = bx + Math.sin(t * 0.25 * sp + i) * 18 + t * 7 * sp * (rnd(i, seed + 3) - 0.3) * drift;
      const y = by - t * 10 * sp * drift + Math.cos(t * 0.2 * sp + i * 1.7) * 10;
      const tw = 0.35 + 0.65 * (0.5 + 0.5 * Math.sin(t * (0.6 + sp) + i * 2.3));
      const r = size * (0.5 + rnd(i, seed + 4) * 1.6);
      const a = alpha * tw * (0.25 + 0.75 * rnd(i, seed + 5));
      ctx.fillStyle = rgba(color, a);
      ctx.beginPath();
      ctx.arc(((x % W) + W) % W, ((y % H) + H) % H, r, 0, 6.2832);
      ctx.fill();
    }
    // A few large out-of-focus motes.
    for (let i = 0; i < 10; i++) {
      const x = area[0] + rnd(i, seed + 7) * (area[2] - area[0]) + Math.sin(t * 0.2 + i) * 30;
      const y = area[1] + rnd(i, seed + 8) * (area[3] - area[1]) - t * 6 * drift;
      const r = 14 + rnd(i, seed + 9) * 30;
      const g = ctx.createRadialGradient(x, y, 0, x, y, r);
      g.addColorStop(0, rgba(color, alpha * 0.10));
      g.addColorStop(1, rgba(color, 0));
      ctx.fillStyle = g;
      ctx.beginPath();
      ctx.arc(x, y, r, 0, 6.2832);
      ctx.fill();
    }
    ctx.restore();
  }

  // ------------------------------------------------------------ classroom
  // A dim computer classroom drawn with a simple pinhole projection.
  // o: { t, camX, camY, camZ, pitch(deg), beam(0..1), screen(row, col) -> 0..1 }
  const ROWS = 6, COLS = 6;
  function drawClassroom(ctx, o) {
    const f = 1250;
    const cx0 = W / 2 + (o.shiftX || 0), cy0 = H / 2 + (o.shiftY || 0);
    const pitch = (o.pitch ?? 10) * Math.PI / 180, cp = Math.cos(pitch), sp = Math.sin(pitch);
    const cam = { x: o.camX || 0, y: o.camY, z: o.camZ };
    const P = (X, Y, Z) => {
      const dx = X - cam.x, dy = Y - cam.y, dz = Z - cam.z;
      const zc = -dy * sp + dz * cp;
      if (zc < 0.4) return null;
      return [cx0 + f * dx / zc, cy0 - f * (dy * cp + dz * sp) / zc, zc];
    };
    const poly = (pts, fill, stroke, lw) => {
      if (pts.some(p => !p)) return false;
      ctx.beginPath();
      ctx.moveTo(pts[0][0], pts[0][1]);
      for (let i = 1; i < pts.length; i++) ctx.lineTo(pts[i][0], pts[i][1]);
      ctx.closePath();
      if (fill) { ctx.fillStyle = fill; ctx.fill(); }
      if (stroke) { ctx.strokeStyle = stroke; ctx.lineWidth = lw || 1; ctx.stroke(); }
      return true;
    };
    const beam = o.beam ?? 1, t = o.t, warm = o.warm ?? 0;
    const winCol = [lerp(205, 255, warm), lerp(232, 231, warm), lerp(240, 199, warm)];
    const zb = 12.4;

    ctx.fillStyle = '#03060a';
    ctx.fillRect(0, 0, W, H);

    // room shell
    const floor = ctx.createLinearGradient(0, cy0 + 40, 0, H);
    floor.addColorStop(0, '#081821');
    floor.addColorStop(1, '#020508');
    poly([P(-5, 0, 0.4), P(5, 0, 0.4), P(5, 0, zb), P(-5, 0, zb)], floor);
    poly([P(-5, 3.5, 0.4), P(5, 3.5, 0.4), P(5, 3.5, zb), P(-5, 3.5, zb)], '#04080d');
    const wallL = ctx.createLinearGradient(0, 0, 500, 0);
    wallL.addColorStop(0, '#0b1a24');
    wallL.addColorStop(1, '#071018');
    poly([P(-5, 0, 0.4), P(-5, 0, zb), P(-5, 3.5, zb), P(-5, 3.5, 0.4)], wallL);
    poly([P(5, 0, 0.4), P(5, 0, zb), P(5, 3.5, zb), P(5, 3.5, 0.4)], '#050b11');
    const back = ctx.createLinearGradient(0, cy0 - 220, 0, cy0 + 160);
    back.addColorStop(0, '#060d14');
    back.addColorStop(1, '#0a1720');
    poly([P(-5, 0, zb), P(5, 0, zb), P(5, 3.5, zb), P(-5, 3.5, zb)], back);
    // blackboard on the back wall
    poly([P(-2.6, 1.0, zb - 0.02), P(2.6, 1.0, zb - 0.02), P(2.6, 2.4, zb - 0.02), P(-2.6, 2.4, zb - 0.02)], 'rgba(8,20,26,0.9)', 'rgba(120,170,185,0.12)', 1);

    // windows, floor light patches and light shafts
    const wins = [[2.5, 4.3], [5.3, 7.1], [8.1, 9.9]];
    for (const [z0, z1] of wins) {
      const q = [P(-5, 1.15, z0), P(-5, 1.15, z1), P(-5, 2.8, z1), P(-5, 2.8, z0)];
      const fx0 = -4.5, fx1 = -0.6, fz = 1.0;
      const patch = [P(fx0, 0, z0 + 0.2), P(fx0, 0, z1 + 0.2), P(fx1, 0, z1 + fz), P(fx1, 0, z0 + fz)];
      const a = P(-5, 2.8, z0), b = P(fx1, 0, z0 + fz);
      const shaft = [P(-5, 2.8, z0), P(-5, 2.8, z1), P(fx1, 0, z1 + fz), P(fx1, 0, z0 + fz)];
      ctx.save();
      ctx.globalCompositeOperation = 'lighter';
      ctx.filter = 'blur(16px)';
      poly(patch, rgba(winCol, 0.14 * beam));
      ctx.filter = 'blur(24px)';
      if (a && b) {
        const sg = ctx.createLinearGradient(a[0], a[1], b[0], b[1]);
        sg.addColorStop(0, rgba(winCol, 0.18 * beam));
        sg.addColorStop(1, rgba(winCol, 0));
        poly(shaft, sg);
      }
      ctx.filter = 'blur(20px)';
      poly(q, rgba(winCol, 0.46 * beam));
      ctx.restore();
      poly(q, rgba(winCol, 0.55 * beam));
    }

    // desks, monitors, chairs (far to near)
    let lit = 0;
    for (let r = ROWS - 1; r >= 0; r--) {
      const zr = 1.9 + r * 1.35;
      for (let c = 0; c < COLS; c++) {
        const x = -3.3 + c * 1.32;
        const b = clamp(o.screen ? o.screen(r, c) : 0);
        lit += b;
        const hw = 0.51, hd = 0.28;
        // desk top and front panel
        poly([P(x - hw, 0.74, zr - hd), P(x + hw, 0.74, zr - hd), P(x + hw, 0.74, zr + hd), P(x - hw, 0.74, zr + hd)], '#101a23');
        poly([P(x - hw, 0, zr - hd), P(x + hw, 0, zr - hd), P(x + hw, 0.74, zr - hd), P(x - hw, 0.74, zr - hd)], '#070c12');
        const e0 = P(x - hw, 0.74, zr - hd), e1 = P(x + hw, 0.74, zr - hd), e2 = P(x - hw, 0.74, zr + hd);
        if (e0 && e1 && e2) {
          ctx.strokeStyle = `rgba(150,200,215,${0.16 * beam + 0.10 * b})`;
          ctx.lineWidth = 1.2;
          ctx.beginPath();
          ctx.moveTo(e2[0], e2[1]);
          ctx.lineTo(e0[0], e0[1]);
          ctx.lineTo(e1[0], e1[1]);
          ctx.stroke();
        }
        // monitor
        const mz = zr + 0.06, mw = 0.28, my0 = 0.88, my1 = 1.22;
        const pa = P(x - mw, my1, mz), pb = P(x + mw, my0, mz);
        if (pa && pb) {
          const rx = pa[0], ry = pa[1], rw = pb[0] - pa[0], rh = pb[1] - pa[1];
          const k = 4.2 / pa[2] * 3;
          ctx.fillStyle = '#04070a';
          ctx.beginPath();
          ctx.roundRect(rx - k, ry - k, rw + 2 * k, rh + 2 * k, k);
          ctx.fill();
          ctx.fillStyle = '#080d13';
          ctx.fillRect(rx, ry, rw, rh);
          if (b > 0.001) {
            ctx.save();
            ctx.globalAlpha = b;
            ctx.shadowColor = 'rgba(110,225,240,0.95)';
            ctx.shadowBlur = (10 + 46 * b) * (4.5 / pa[2]);
            const g = ctx.createLinearGradient(0, ry, 0, ry + rh);
            g.addColorStop(0, '#effcff');
            g.addColorStop(1, '#8fdcec');
            ctx.fillStyle = g;
            ctx.fillRect(rx, ry, rw, rh);
            ctx.shadowBlur = 0;
            ctx.fillStyle = 'rgba(22,110,130,0.6)';
            ctx.fillRect(rx, ry, rw, rh * 0.17);
            ctx.fillStyle = 'rgba(22,110,130,0.30)';
            for (let i = 0; i < 3; i++) {
              ctx.fillRect(rx + rw * 0.08, ry + rh * (0.34 + 0.19 * i), rw * (0.45 + 0.3 * rnd(r * 7 + c, i)), Math.max(1, rh * 0.07));
            }
            ctx.restore();
            const sp = P(x, 0.74, zr - 0.06);
            if (sp) {
              const rg = ctx.createRadialGradient(sp[0], sp[1], 0, sp[0], sp[1], rw * 1.25);
              rg.addColorStop(0, `rgba(120,220,240,${0.26 * b})`);
              rg.addColorStop(1, 'rgba(120,220,240,0)');
              ctx.save();
              ctx.globalCompositeOperation = 'lighter';
              ctx.fillStyle = rg;
              ctx.beginPath();
              ctx.ellipse(sp[0], sp[1], rw * 1.25, rw * 0.3, 0, 0, 6.2832);
              ctx.fill();
              ctx.restore();
            }
          } else {
            const g2 = ctx.createLinearGradient(rx, ry, rx + rw, ry + rh);
            g2.addColorStop(0, `rgba(130,175,195,${0.12 * beam})`);
            g2.addColorStop(0.55, 'rgba(130,175,195,0)');
            ctx.fillStyle = g2;
            ctx.fillRect(rx, ry, rw, rh);
          }
        }
        // chair back
        const cz = zr - 0.62;
        const ca = P(x - 0.21, 0.93, cz), cb = P(x + 0.21, 0.46, cz);
        if (ca && cb) {
          ctx.fillStyle = '#04070a';
          ctx.beginPath();
          ctx.roundRect(ca[0], ca[1], cb[0] - ca[0], cb[1] - ca[1], 5);
          ctx.fill();
          ctx.strokeStyle = `rgba(140,185,200,${0.10 * beam + 0.12 * b})`;
          ctx.lineWidth = 1;
          ctx.stroke();
        }
      }
    }
    // ambient glow when screens are on
    const mean = lit / (ROWS * COLS);
    if (mean > 0.001) {
      softLight(ctx, W / 2, H * 0.56, 1100, [70, 190, 210], 0.22 * mean);
      softLight(ctx, W / 2, H * 0.7, 700, [150, 230, 240], 0.10 * mean);
    }
    return mean;
  }

  // ------------------------------------------------------------ sea + logo
  // A soft back-view head-and-shoulders silhouette. Used as a foreground
  // depth layer; no facial features, so it reads as "a student", not a fake
  // person.
  function drawSilhouette(ctx, o = {}) {
    const x = o.x ?? W / 2, y = o.y ?? H, s = o.s ?? 1;
    const blur = o.blur ?? 0, rim = o.rim ?? [110, 220, 235], rimA = o.rimA ?? 0.35;
    const shape = () => {
      ctx.beginPath();
      ctx.ellipse(x, y - 455 * s, 100 * s, 122 * s, 0, 0, 6.2832);
      ctx.fill();
      ctx.beginPath();
      ctx.moveTo(x - 300 * s, y);
      ctx.bezierCurveTo(x - 290 * s, y - 250 * s, x - 160 * s, y - 340 * s, x - 72 * s, y - 352 * s);
      ctx.lineTo(x + 72 * s, y - 352 * s);
      ctx.bezierCurveTo(x + 160 * s, y - 340 * s, x + 290 * s, y - 250 * s, x + 300 * s, y);
      ctx.closePath();
      ctx.fill();
    };
    ctx.save();
    ctx.beginPath();
    ctx.rect(x - 340 * s, y - 700 * s, 370 * s, 720 * s);
    ctx.clip();
    ctx.filter = `blur(${(blur + 16).toFixed(1)}px)`;
    ctx.fillStyle = rgba(rim, rimA);
    shape();
    ctx.restore();
    ctx.save();
    ctx.filter = blur > 0.05 ? `blur(${blur.toFixed(1)}px)` : 'none';
    ctx.fillStyle = 'rgba(2,5,8,0.97)';
    shape();
    ctx.restore();
  }

  function drawSea(ctx, t, o) {
    const hz = o.horizon, glow = o.glow;
    const sky = ctx.createLinearGradient(0, 0, 0, hz);
    sky.addColorStop(0, '#02050a');
    sky.addColorStop(0.72, '#051520');
    sky.addColorStop(1, '#0a2c38');
    ctx.fillStyle = sky;
    ctx.fillRect(0, 0, W, hz);
    const water = ctx.createLinearGradient(0, hz, 0, H);
    water.addColorStop(0, '#0a2a36');
    water.addColorStop(0.35, '#061820');
    water.addColorStop(1, '#020508');
    ctx.fillStyle = water;
    ctx.fillRect(0, hz, W, H - hz);
    softLight(ctx, W / 2, hz, 980, [80, 215, 210], 0.30 * glow);
    softLight(ctx, W / 2, hz, 360, [200, 245, 240], 0.20 * glow);
    ctx.save();
    ctx.globalCompositeOperation = 'lighter';
    for (let i = 0; i < 64; i++) {
      const z = 1.5 + i * 0.9;
      const y = hz + 1150 / z;
      if (y > H + 30) continue;
      const amp = 1.2 + 16 / z;
      const a = (0.03 + 0.22 / z) * (0.35 + 0.65 * glow);
      ctx.lineWidth = 0.5 + 3.2 / z;
      ctx.beginPath();
      for (let x = -20; x <= W + 20; x += 24) {
        const yy = y + amp * Math.sin(x * (0.004 + 0.012 / z) + t * (0.5 + 0.9 / z) + i * 1.9)
          + amp * 0.4 * Math.sin(x * 0.011 + t * 0.7 + i);
        if (x === -20) ctx.moveTo(x, yy); else ctx.lineTo(x, yy);
      }
      const g = ctx.createLinearGradient(0, 0, W, 0);
      g.addColorStop(0, 'rgba(110,225,220,0)');
      g.addColorStop(0.5, `rgba(150,240,232,${a.toFixed(3)})`);
      g.addColorStop(1, 'rgba(110,225,220,0)');
      ctx.strokeStyle = g;
      ctx.stroke();
    }
    ctx.restore();
  }

  const assets = { logo: null, logoPaths: [] };
  const sweepCanvas = document.createElement('canvas');
  sweepCanvas.width = 640;
  sweepCanvas.height = 640;
  const sweepCtx = sweepCanvas.getContext('2d');

  function drawPartial(ctx, pts, k) {
    const seg = [];
    let total = 0;
    for (let i = 0; i < pts.length; i++) {
      const a = pts[i], b = pts[(i + 1) % pts.length];
      const d = Math.hypot(b[0] - a[0], b[1] - a[1]);
      seg.push(d);
      total += d;
    }
    let remain = total * k;
    ctx.beginPath();
    ctx.moveTo(pts[0][0], pts[0][1]);
    for (let i = 0; i < pts.length && remain > 0; i++) {
      const a = pts[i], b = pts[(i + 1) % pts.length], d = seg[i];
      if (d <= remain) {
        ctx.lineTo(b[0], b[1]);
        remain -= d;
      } else {
        const u = remain / d;
        ctx.lineTo(lerp(a[0], b[0], u), lerp(a[1], b[1], u));
        remain = 0;
      }
    }
    ctx.stroke();
  }

  // o: { x, y, size, outline 0..1, fill 0..1, sweep -1 or 0..1, alpha }
  function drawLogo(ctx, o) {
    const img = assets.logo;
    if (!img) return;
    const s = o.size / img.width;
    const ox = o.x - o.size / 2, oy = o.y - o.size / 2;
    ctx.save();
    ctx.translate(ox, oy);
    ctx.scale(s, s);
    if (o.outline > 0) {
      const paths = assets.logoPaths, n = paths.length, span = 0.55;
      ctx.lineJoin = 'round';
      ctx.lineCap = 'round';
      ctx.lineWidth = 2.4 / s;
      ctx.strokeStyle = `rgba(175,240,235,${(0.9 * (1 - 0.75 * o.fill)).toFixed(3)})`;
      ctx.shadowColor = 'rgba(95,220,215,0.9)';
      ctx.shadowBlur = 14;
      for (let i = 0; i < n; i++) {
        const k = clamp((o.outline - (i / n) * span) / (1 - span));
        if (k > 0) drawPartial(ctx, paths[i].points, k);
      }
      ctx.shadowBlur = 0;
    }
    if (o.fill > 0) {
      ctx.globalAlpha = clamp(o.fill * (o.alpha ?? 1));
      ctx.drawImage(img, 0, 0);
    }
    ctx.restore();
    if (o.sweep >= 0 && o.sweep <= 1 && o.fill > 0.5) {
      const size = Math.round(o.size);
      sweepCtx.globalCompositeOperation = 'source-over';
      sweepCtx.clearRect(0, 0, 640, 640);
      sweepCtx.drawImage(img, 0, 0, size, size);
      sweepCtx.globalCompositeOperation = 'source-atop';
      const pos = lerp(-0.4, 1.4, o.sweep) * size;
      const band = 0.2 * size;
      const g = sweepCtx.createLinearGradient(pos - band, 0, pos + band, band * 0.9);
      g.addColorStop(0, 'rgba(255,255,255,0)');
      g.addColorStop(0.5, 'rgba(255,255,255,0.85)');
      g.addColorStop(1, 'rgba(255,255,255,0)');
      sweepCtx.fillStyle = g;
      sweepCtx.fillRect(0, 0, size, size);
      ctx.save();
      ctx.globalCompositeOperation = 'lighter';
      ctx.drawImage(sweepCanvas, 0, 0, size, size, ox, oy, size, size);
      ctx.restore();
    }
  }

  window.ENG = {
    W, H, clamp, lerp, prog, E, rnd, rgba, fmt, el, css, Caption,
    fillBg, softLight, vignette, drawDust, drawClassroom, drawSilhouette, drawSea, drawLogo, assets,
  };
})();
