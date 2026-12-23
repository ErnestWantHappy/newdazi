// shots.js — the ten shots of the film. Each shot is { dur, init(root), render(t) }.
// render(t) is a pure function of the local shot time t (seconds) and must also
// work slightly before 0 and after dur (transition handles).
(function () {
  'use strict';
  const { W, H, clamp, lerp, prog, E, rnd, rgba, fmt, el, css, Caption, fillBg, softLight, vignette, drawDust, drawClassroom, drawSilhouette, drawSea, drawLogo, assets } = window.ENG;
  const canvas = document.getElementById('bg');
  const ctx = canvas.getContext('2d');
  const ui = document.getElementById('ui');
  const fadeEl = document.getElementById('fade');
  const SHOTS = {};
  const UI = {};
  const def = (id, dur, init, render) => { SHOTS[id] = { id, dur, init, render, root: null }; };
  const setFade = v => { fadeEl.style.opacity = clamp(v).toFixed(4); };

  function panel(parent, name, width) {
    const p = el('div', 'panel', parent);
    p.style.width = width + 'px';
    el('img', '', p).src = UI[name].src;
    return p;
  }
  function label(parent, text, width, height) {
    const l = el('div', 'plabel', parent, text);
    l.style.position = 'absolute';
    l.style.left = '0';
    l.style.top = '0';
    l.style.transformOrigin = `${width / 2}px ${height / 2 + 46}px`;
    return l;
  }
  function tag(root, n, text, left = 150, top = 176) {
    const t = el('div', 'tag', root, `<i></i><b>${n}</b>${text}`);
    t.style.left = left + 'px';
    t.style.top = top + 'px';
    return t;
  }
  function stat(parent, x, y, unit, sub) {
    const s = el('div', 'stat', parent, `<div class="bar"></div><div class="num"><span class="v"></span><small>${unit}</small></div><div class="lbl">${sub || ''}</div>`);
    s.style.left = x + 'px';
    s.style.top = y + 'px';
    return { root: s, v: s.querySelector('.v'), sub: s.querySelector('.lbl') };
  }
  const tagIn = (t, t0, t1) => E.out(prog(t, t0, 0.8)) * (1 - E.inOut(prog(t, t1, 0.6)));

  // ============================================================ s01 empty classroom
  const S1 = {};
  def('s01', 4, root => {
    S1.clock = el('div', 'clock', root, '<i></i>07:40<em>晨 · 机房</em>');
    S1.cap = new Caption(root, { text: '一堂课，只有四十分钟。', x: W / 2, y: 846, size: 56, t0: 0.9, t1: 3.7, hold: 0.5 });
  }, t => {
    const k = clamp(t / 4);
    drawClassroom(ctx, { t, camZ: lerp(-2.05, -1.5, E.sine(k)), camY: lerp(2.08, 2.0, k), pitch: 10, beam: 1, warm: 1, screen: () => 0 });
    drawDust(ctx, t, { n: 190, area: [0, 100, 1250, 1040], alpha: 0.55, seed: 1 });
    vignette(ctx, 0.78);
    const a = E.out(prog(t, 0.3, 1.0));
    css(S1.clock, { o: a * (1 - E.inOut(prog(t, 3.4, 0.5))), x: (1 - a) * -14 });
    S1.cap.render(t);
    setFade(1 - E.inOut(prog(t, 0, 1.5)));
  });

  // ============================================================ s02 forty screens
  const S2 = {};
  const TW = 168, TH = 104, TG = 26, GX = (W - (8 * TW + 7 * TG)) / 2, GY = 176;
  def('s02', 5, root => {
    S2.cap1 = new Caption(root, { text: '四十个孩子　四十种节奏', x: W / 2, y: 838, size: 50, t0: 0.45, t1: 2.85, hold: 0.4 });
    S2.cap2 = new Caption(root, { text: '谁在跟上？谁在掉队？', x: W / 2, y: 838, size: 50, t0: 3.05, t1: 4.7, hold: 0.3,
      colors: { '跟': 'teal', '上': 'teal', '掉': 'amber', '队': 'amber' } });
  }, t => {
    fillBg(ctx, '#061620', '#03060a');
    softLight(ctx, W / 2, 430, 1000, [40, 140, 170], 0.14);
    const k = clamp(t / 5), sc = lerp(1.0, 1.08, E.sine(k));
    ctx.save();
    ctx.translate(W / 2, 486);
    ctx.scale(sc, sc);
    ctx.rotate(lerp(-0.006, 0.006, k));
    ctx.translate(-W / 2, -486);
    for (let i = 0; i < 40; i++) {
      const r = (i / 8) | 0, c = i % 8;
      const x = GX + c * (TW + TG), y = GY + r * (TH + TG);
      const lag = rnd(i, 12) < 0.15;
      const speed = lag ? 0.10 + rnd(i, 11) * 0.12 : 0.45 + rnd(i, 11) * 1.25;
      const ap = E.out(prog(t, 0.05 + i * 0.012, 0.5));
      const typed = clamp(t * speed / 3.2);
      const warn = lag ? E.inOut(prog(t, 2.7 + rnd(i, 13) * 0.5, 0.6)) : 0;
      ctx.globalAlpha = ap * (1 - 0.45 * warn);
      ctx.fillStyle = 'rgba(11,24,33,0.92)';
      ctx.beginPath();
      ctx.roundRect(x, y, TW, TH, 10);
      ctx.fill();
      ctx.lineWidth = 1.2;
      ctx.strokeStyle = warn > 0 ? rgba([240, 168, 104], 0.12 + 0.55 * warn) : rgba([140, 215, 230], 0.10 + 0.22 * speed / 1.7);
      ctx.stroke();
      ctx.fillStyle = rgba([140, 215, 230], 0.22);
      ctx.fillRect(x + 14, y + 14, 46, 5);
      const total = 27, shown = Math.floor(typed * total);
      for (let d = 0; d < total; d++) {
        const row = (d / 9) | 0, col = d % 9;
        ctx.fillStyle = d < shown ? rgba(warn > 0.5 ? [240, 168, 104] : [190, 240, 245], 0.85 - row * 0.15) : rgba([140, 215, 230], 0.08);
        ctx.fillRect(x + 14 + col * 16, y + 36 + row * 18, 11, 5);
      }
      if (shown < total && warn < 0.5) {
        const row = (shown / 9) | 0, col = shown % 9;
        ctx.fillStyle = 'rgba(150,240,250,0.95)';
        ctx.fillRect(x + 14 + col * 16 - 1, y + 33 + row * 18, 2, 11);
      }
    }
    ctx.restore();
    ctx.globalAlpha = 1;
    drawSilhouette(ctx, { x: 1730, y: 1125, s: 1.02, blur: 11, rim: [120, 220, 235], rimA: 0.22 });
    drawDust(ctx, t, { n: 90, alpha: 0.22, seed: 2 });
    vignette(ctx, 0.7);
    S2.cap1.render(t);
    S2.cap2.render(t);
    setFade(0);
  });

  // ============================================================ s03 light and logo
  const S3 = {};
  def('s03', 5, root => {
    S3.cap = new Caption(root, { text: '信息科技学业测评平台', x: W / 2, y: 742, size: 40, t0: 3.3, t1: 5.6, hold: 0.5 });
  }, t => {
    drawSea(ctx, t, { horizon: 660, glow: E.inOut(prog(t, 0, 2.6)) });
    drawLogo(ctx, { x: W / 2, y: 420, size: 430, outline: E.inOut(prog(t, 0.35, 2.6)), fill: E.inOut(prog(t, 2.3, 1.4)),
      sweep: t > 3.3 && t < 4.9 ? E.sine(prog(t, 3.3, 1.6)) : -1, alpha: 1 });
    softLight(ctx, W / 2, 420, 520, [90, 220, 215], 0.10 * E.inOut(prog(t, 2.3, 1.6)));
    drawDust(ctx, t, { n: 110, alpha: 0.3, seed: 3, color: [190, 245, 240] });
    vignette(ctx, 0.72);
    S3.cap.render(t);
    setFade(0);
  });

  // ============================================================ s04 the classroom lights up
  const S4 = {};
  def('s04', 4, root => {
    S4.cap = new Caption(root, { text: '如果，每一间教室，都有光。', x: W / 2, y: 846, size: 56, t0: 0.5, t1: 3.75, hold: 0.5 });
  }, t => {
    const k = clamp(t / 4);
    const on = (r, c) => {
      const p = prog(t, 0.3 + r * 0.36 + c * 0.05, 0.55);
      if (p <= 0) return 0;
      return clamp(E.out(p) + (p < 1 ? 0.22 * Math.sin(p * Math.PI * 3) * (1 - p) : 0));
    };
    drawClassroom(ctx, { t, camZ: lerp(-1.35, -2.15, E.sine(k)), camY: lerp(2.0, 2.55, E.sine(k)), pitch: lerp(10, 12.5, k),
      beam: lerp(1, 0.4, E.inOut(prog(t, 0.3, 2.6))), warm: 0.5, screen: on });
    drawDust(ctx, t, { n: 150, area: [0, 100, 1250, 1040], alpha: 0.4, seed: 1 });
    vignette(ctx, 0.7);
    S4.cap.render(t);
    setFade(0);
  });

  // ============================================================ s05 lesson preparation
  const S5 = {};
  def('s05', 7, root => {
    const world = el('div', 'world', root);
    S5.world = world;
    S5.aw = 1120;
    S5.ah = S5.aw * UI.teacher.h / UI.teacher.w;
    S5.bw = 840;
    S5.bh = S5.bw * UI.books.h / UI.books.w;
    S5.A = panel(world, 'teacher', S5.aw);
    S5.labA = label(world, '教师首页 · 课程与课堂', S5.aw, S5.ah);
    S5.B = panel(world, 'books', S5.bw);
    S5.labB = label(world, '电子教材与教学资源', S5.bw, S5.bh);
    S5.st1 = stat(world, 150, 716, '册教材', '');
    S5.st2 = stat(world, 450, 716, '个课例', '');
    S5.tag = tag(root, '01', '备课', 1560, 176);
    S5.cap = new Caption(root, { text: '备课，从一本书，到一整套课。', x: W / 2, y: 856, size: 54, t0: 1.0, t1: 6.1, hold: 0.6 });
  }, t => {
    const k = clamp(t / 7);
    fillBg(ctx, '#071520', '#03070c');
    softLight(ctx, 360, 140, 950, [60, 170, 200], 0.17);
    softLight(ctx, 1560, 940, 800, [40, 150, 130], 0.09);
    drawDust(ctx, t, { n: 120, alpha: 0.26, seed: 5 });
    vignette(ctx, 0.62);
    css(S5.world, { x: lerp(46, -46, E.sine(k)), ry: lerp(-1.5, 1.5, k) });

    const a = E.out(prog(t, 0.05, 1.4));
    const ax = 760, ay = 446, z = lerp(-460, -90, a), ry = lerp(32, 17, a) + k * 2;
    css(S5.A, { x: ax - S5.aw / 2, y: ay - S5.ah / 2 + (1 - a) * 36, z, ry, rx: 1.5, o: a, blur: (1 - a) * 12 });
    css(S5.labA, { x: ax - S5.aw / 2, y: ay - S5.ah / 2 - 46, z, ry, rx: 1.5, o: a * 0.85 });

    const b = E.out(prog(t, 1.6, 1.3));
    const bx = lerp(2150, 1480, b), by = 566, bz = lerp(-160, 80, b), bry = lerp(-34, -19, b) - k * 2;
    css(S5.B, { x: bx - S5.bw / 2, y: by - S5.bh / 2 + (1 - b) * 30, z: bz, ry: bry, rx: 1.5, o: b, blur: (1 - b) * 10 });
    css(S5.labB, { x: bx - S5.bw / 2, y: by - S5.bh / 2 - 46, z: bz, ry: bry, rx: 1.5, o: b * 0.85 });

    const a1 = E.out(prog(t, 2.3, 0.8)), a2 = E.out(prog(t, 3.5, 0.8));
    S5.st1.v.textContent = fmt(16 * E.out(prog(t, 2.3, 1.1)));
    S5.st1.sub.textContent = fmt(1840 * E.out(prog(t, 2.4, 1.2))) + ' 页';
    S5.st2.v.textContent = fmt(327 * E.out(prog(t, 3.5, 1.1)));
    S5.st2.sub.textContent = fmt(1050 * E.out(prog(t, 3.6, 1.2))) + ' 份资源';
    css(S5.st1.root, { o: a1, x: (1 - a1) * -24 });
    css(S5.st2.root, { o: a2, x: (1 - a2) * -24 });
    css(S5.tag, { o: tagIn(t, 0.2, 6.3), x: (1 - E.out(prog(t, 0.2, 0.8))) * -16 });
    S5.cap.render(t);
    setFade(0);
  });

  // ============================================================ s06 practice
  const S6 = {};
  const T6 = [0.5, 1.7, 2.9, 4.1, 5.3];
  const TYPE_TEXT = '信息科技让未来更清晰';
  const CODE_TOKENS = [
    { t: 'for', c: 'kw' }, { t: ' i ', c: '' }, { t: 'in', c: 'kw' }, { t: ' range(3):', c: '' },
    { t: '\n    print(', c: '' }, { t: '"Hello"', c: 'st' }, { t: ')', c: '' },
  ];
  function codeHtml(n) {
    let out = '', left = n;
    for (const tk of CODE_TOKENS) {
      if (left <= 0) break;
      const part = tk.t.slice(0, left);
      left -= part.length;
      out += tk.c ? `<span class="${tk.c}">${part}</span>` : part;
    }
    return out;
  }
  function qcard(parent, title, en, bodyHtml) {
    const c = el('div', 'qcard', parent, `<div class="glow"></div><div class="hd"><span>${title}</span><i>${en}</i></div><div class="body">${bodyHtml}</div>`);
    return { root: c, glow: c.querySelector('.glow'), body: c.querySelector('.body') };
  }
  def('s06', 7, root => {
    const world = el('div', 'world', root);
    S6.world = world;
    const cards = [];
    cards.push(qcard(world, '选择题', '单选',
      '<div class="stem" style="width:88%"></div><div class="stem" style="width:64%"></div>' +
      [0, 1, 2, 3].map(() => '<div class="opt"><s><b class="fill"></b></s><u></u></div>').join('')));
    cards.push(qcard(world, '判断题', '对错',
      '<svg class="judge" viewBox="0 0 150 150"><circle cx="75" cy="75" r="70"/><path d="M40 78 L66 104 L112 54"/></svg><div class="jlabel">正确</div>'));
    cards.push(qcard(world, '操作题', '流程图',
      '<svg class="flow" viewBox="0 0 252 270">' +
      '<rect class="f1" x="76" y="8" width="100" height="40" rx="20"/><text class="f1" x="126" y="29">开始</text>' +
      '<line class="f2" x1="126" y1="48" x2="126" y2="82"/>' +
      '<polygon class="f3" points="126,82 178,124 126,166 74,124"/><text class="f3" x="126" y="125">判断</text>' +
      '<line class="f4" x1="126" y1="166" x2="126" y2="200"/>' +
      '<rect class="f5" x="66" y="200" width="120" height="40" rx="8"/><text class="f5" x="126" y="221">输出</text>' +
      '<circle class="dot" r="5" fill="#f3c878"/></svg>'));
    cards.push(qcard(world, '打字题', '实时榜',
      '<div class="typed"><span class="tx"></span><span class="caret"></span></div><div class="speed"><span class="v">0</span><small>字/分</small></div><div class="rank"></div>'));
    cards.push(qcard(world, 'Python', '判题', '<div class="code"></div><div class="out"></div><div class="pass">通过</div>'));
    S6.cards = cards;

    // card 1: choice options
    S6.opts = [...cards[0].body.querySelectorAll('.opt')];
    // card 2: check mark
    S6.check = cards[1].body.querySelector('path');
    S6.check.style.strokeDasharray = '130';
    S6.jlabel = cards[1].body.querySelector('.jlabel');
    // card 3: flowchart parts
    S6.flow = [1, 2, 3, 4, 5].map(n => [...cards[2].body.querySelectorAll('.f' + n)]);
    S6.dot = cards[2].body.querySelector('.dot');
    // card 4: typing and live rank
    S6.tx = cards[3].body.querySelector('.tx');
    S6.caret = cards[3].body.querySelector('.caret');
    S6.speed = cards[3].body.querySelector('.speed .v');
    const rank = cards[3].body.querySelector('.rank');
    const names = [['小宇', 92, false], ['朵朵', 88, false], ['我', 86, true], ['一鸣', 84, false], ['小满', 81, false]];
    S6.rows = names.map(([nm, v, me]) => {
      const row = el('div', 'row' + (me ? ' me' : ''), rank, `<b></b><span>${nm}</span><em>${v}</em>`);
      return { row, v, me, em: row.querySelector('em'), b: row.querySelector('b') };
    });
    // card 5: python
    S6.code = cards[4].body.querySelector('.code');
    S6.out = cards[4].body.querySelector('.out');
    S6.pass = cards[4].body.querySelector('.pass');

    S6.tag = tag(root, '02', '练习');
    S6.cap = new Caption(root, { text: '练习，不必等到下课。', x: W / 2, y: 800, size: 54, t0: 1.0, t1: 6.0, hold: 0.6, sub: '选择 · 判断 · 操作 · 打字 · Python 实时判题' });
  }, t => {
    const k = clamp(t / 7);
    fillBg(ctx, '#06141d', '#03060a');
    softLight(ctx, W / 2, 520, 1100, [50, 160, 190], 0.14);
    softLight(ctx, 300, 1000, 700, [40, 150, 130], 0.08);
    drawDust(ctx, t, { n: 110, alpha: 0.24, seed: 6 });
    vignette(ctx, 0.62);
    css(S6.world, { ry: lerp(-3, 3, k), rx: 1.5 });

    S6.cards.forEach((c, i) => {
      const ap = E.out(prog(t, 0.05 + i * 0.09, 0.7));
      const act = E.out(prog(t, T6[i], 0.45)) * (1 - 0.62 * E.inOut(prog(t, T6[i] + 1.0, 0.6)));
      css(c.root, { x: 138 + i * 336, y: 262 + (1 - ap) * 46 - act * 10, s: 1 + 0.04 * act, o: ap * (0.6 + 0.4 * act) });
      c.glow.style.opacity = act.toFixed(3);
    });

    // 1 choice: option B gets selected
    let u = t - T6[0];
    S6.opts.forEach((o, i) => {
      const sel = i === 1 ? E.out(prog(u, 0.5, 0.4)) : 0;
      o.querySelector('.fill').style.opacity = sel.toFixed(3);
      o.style.background = `rgba(95,212,232,${(0.16 * sel).toFixed(3)})`;
      o.style.borderColor = `rgba(110,225,235,${(0.06 + 0.6 * sel).toFixed(3)})`;
    });

    // 2 true/false: the check mark is drawn
    u = t - T6[1];
    const jk = E.inOut(prog(u, 0.35, 0.6));
    S6.check.style.strokeDashoffset = (130 * (1 - jk)).toFixed(2);
    S6.jlabel.style.opacity = E.out(prog(u, 0.8, 0.5)).toFixed(3);

    // 3 operation: flowchart builds up and a token runs through it
    u = t - T6[2];
    S6.flow.forEach((parts, i) => parts.forEach(p => { p.style.opacity = E.out(prog(u, 0.15 + i * 0.2, 0.4)).toFixed(3); }));
    const dk = clamp(prog(u, 0.9, 1.0));
    const dy = dk < 0.24 ? lerp(48, 82, dk / 0.24) : dk < 0.76 ? lerp(82, 166, (dk - 0.24) / 0.52) : lerp(166, 200, (dk - 0.76) / 0.24);
    S6.dot.setAttribute('cy', dy.toFixed(2));
    S6.dot.style.opacity = (E.out(prog(u, 0.9, 0.2)) * (1 - E.inOut(prog(u, 1.9, 0.3)))).toFixed(3);

    // 4 typing: characters appear, speed counts up, "me" climbs one place
    u = t - T6[3];
    const typed = Math.floor(clamp(prog(u, 0.1, 1.0)) * TYPE_TEXT.length + 1e-6);
    S6.tx.textContent = TYPE_TEXT.slice(0, typed);
    S6.caret.style.opacity = (0.35 + 0.65 * (0.5 + 0.5 * Math.sin(t * 9))).toFixed(3);
    const mySpeed = Math.round(91 * E.out(prog(u, 0.1, 1.0)));
    S6.speed.textContent = mySpeed;
    const move = E.inOut(prog(u, 1.05, 0.55));
    S6.rows.forEach((r, i) => {
      const order = i === 1 ? lerp(1, 2, move) : i === 2 ? lerp(2, 1, move) : i;
      const ap = E.out(prog(u, 0.1 + i * 0.07, 0.4));
      r.row.style.transform = `translateY(${(order * 33).toFixed(2)}px)`;
      r.row.style.opacity = ap.toFixed(3);
      if (r.me) r.em.textContent = mySpeed;
      r.b.textContent = String(Math.round(order) + 1);
    });

    // 5 python: code typed, output printed, "passed" badge
    u = t - T6[4];
    S6.code.innerHTML = codeHtml(Math.floor(clamp(prog(u, 0.1, 0.8)) * 40 + 1e-6));
    const printed = [1.0, 1.15, 1.3].filter(x => u >= x).length;
    S6.out.innerHTML = printed ? Array.from({ length: printed }, () => 'Hello').join('<br>') : '';
    S6.out.style.opacity = (u >= 1.0 ? 1 : 0).toFixed(3);
    const pk = E.out(prog(u, 1.5, 0.4));
    css(S6.pass, { o: pk, s: 0.7 + 0.3 * pk });

    css(S6.tag, { o: tagIn(t, 0.2, 6.2), x: (1 - E.out(prog(t, 0.2, 0.8))) * -16 });
    S6.cap.render(t);
    setFade(0);
  });

  // ============================================================ s07 grading and analytics
  const S7 = { vals: [58, 63, 61, 70, 74, 79, 86], pick: 26 };
  def('s07', 6, root => {
    S7.tag = tag(root, '03', '批改与学情');
    S7.cap = new Caption(root, { text: '每一个分数背后，都有一个具体的孩子。', x: W / 2, y: 846, size: 54, t0: 0.7, t1: 5.35, hold: 0.5 });
  }, t => {
    fillBg(ctx, '#06141d', '#03060a');
    softLight(ctx, 560, 500, 900, [50, 150, 180], 0.13);
    softLight(ctx, 1440, 520, 700, [200, 150, 70], 0.07);
    drawDust(ctx, t, { n: 100, alpha: 0.22, seed: 7 });
    vignette(ctx, 0.62);
    const k = clamp(t / 6);
    ctx.save();
    ctx.translate(W / 2, H / 2);
    ctx.scale(lerp(1.0, 1.035, E.sine(k)), lerp(1.0, 1.035, E.sine(k)));
    ctx.translate(-W / 2, -H / 2);

    // left: score trend
    const px = 160, py = 262, pw = 860, ph = 500;
    ctx.fillStyle = 'rgba(8,18,25,0.72)';
    ctx.beginPath();
    ctx.roundRect(px, py, pw, ph, 18);
    ctx.fill();
    ctx.strokeStyle = 'rgba(255,255,255,0.07)';
    ctx.lineWidth = 1;
    ctx.stroke();
    ctx.font = '300 20px SansSC';
    ctx.fillStyle = 'rgba(233,238,242,0.75)';
    ctx.textAlign = 'left';
    ctx.fillText('班级均分 · 第 1–7 课', px + 36, py + 52);
    const base = py + ph - 70, hmax = 320, x0 = px + 86, step = 104;
    ctx.strokeStyle = 'rgba(255,255,255,0.05)';
    for (let g = 0; g <= 4; g++) {
      ctx.beginPath();
      ctx.moveTo(px + 36, base - g * hmax / 4);
      ctx.lineTo(px + pw - 36, base - g * hmax / 4);
      ctx.stroke();
    }
    const pts = S7.vals.map((v, i) => [x0 + i * step, base - v / 100 * hmax]);
    S7.vals.forEach((v, i) => {
      const b = E.out(prog(t, 0.3 + i * 0.16, 0.7));
      const [bx, by] = pts[i];
      const g = ctx.createLinearGradient(0, by, 0, base);
      const last = i === S7.vals.length - 1;
      g.addColorStop(0, last ? 'rgba(243,200,120,0.75)' : 'rgba(95,212,232,0.55)');
      g.addColorStop(1, last ? 'rgba(243,200,120,0.06)' : 'rgba(95,212,232,0.05)');
      ctx.fillStyle = g;
      ctx.fillRect(bx - 26, base - (base - by) * b, 52, (base - by) * b);
      ctx.font = '300 16px SansSC';
      ctx.fillStyle = `rgba(233,238,242,${(0.5 * b).toFixed(3)})`;
      ctx.textAlign = 'center';
      ctx.fillText('第' + (i + 1) + '课', bx, base + 30);
    });
    const lk = E.inOut(prog(t, 1.0, 2.3));
    let head = null;
    if (lk > 0) {
      const segs = 6, upto = lk * segs;
      ctx.save();
      ctx.shadowColor = 'rgba(243,200,120,0.9)';
      ctx.shadowBlur = 18;
      ctx.strokeStyle = '#f3c878';
      ctx.lineWidth = 3;
      ctx.lineJoin = 'round';
      ctx.lineCap = 'round';
      ctx.beginPath();
      head = pts[0];
      ctx.moveTo(pts[0][0], pts[0][1]);
      for (let i = 0; i < segs && i < upto; i++) {
        const a = pts[i], b = pts[i + 1];
        const f = clamp(upto - i);
        const mx = (a[0] + b[0]) / 2;
        const c1 = [mx, a[1]], c2 = [mx, b[1]];
        if (f >= 1) {
          ctx.bezierCurveTo(c1[0], c1[1], c2[0], c2[1], b[0], b[1]);
          head = b;
        } else {
          // partial cubic by sampling
          for (let s = 1; s <= 12; s++) {
            const q = s / 12 * f, r = 1 - q;
            const x = r * r * r * a[0] + 3 * r * r * q * c1[0] + 3 * r * q * q * c2[0] + q * q * q * b[0];
            const y = r * r * r * a[1] + 3 * r * r * q * c1[1] + 3 * r * q * q * c2[1] + q * q * q * b[1];
            ctx.lineTo(x, y);
            head = [x, y];
          }
        }
      }
      ctx.stroke();
      ctx.fillStyle = '#fff3d6';
      ctx.beginPath();
      ctx.arc(head[0], head[1], 5, 0, 6.2832);
      ctx.fill();
      ctx.restore();
    }

    // right: forty students as dots; one of them is picked out
    const qx = 1080, qy = 262, qw = 680, qh = 500;
    ctx.fillStyle = 'rgba(8,18,25,0.72)';
    ctx.beginPath();
    ctx.roundRect(qx, qy, qw, qh, 18);
    ctx.fill();
    ctx.strokeStyle = 'rgba(255,255,255,0.07)';
    ctx.stroke();
    ctx.font = '300 20px SansSC';
    ctx.fillStyle = 'rgba(233,238,242,0.75)';
    ctx.textAlign = 'left';
    ctx.fillText('班级对比 · 40 人', qx + 36, qy + 52);
    const pick = E.inOut(prog(t, 2.8, 0.7));
    let dotPos = null;
    for (let i = 0; i < 40; i++) {
      const r = (i / 8) | 0, c = i % 8;
      const dx = qx + 86 + c * 73, dy = qy + 122 + r * 78;
      const ap = E.out(prog(t, 0.4 + i * 0.02, 0.5));
      const lvl = 0.3 + 0.6 * rnd(i, 31);
      if (i === S7.pick) {
        dotPos = [dx, dy];
        ctx.fillStyle = rgba([95, 212, 232], ap * lvl * (1 - pick));
        ctx.beginPath();
        ctx.arc(dx, dy, 6.5, 0, 6.2832);
        ctx.fill();
        if (pick > 0) {
          ctx.save();
          ctx.shadowColor = 'rgba(243,200,120,0.95)';
          ctx.shadowBlur = 30;
          ctx.fillStyle = '#f3c878';
          ctx.beginPath();
          ctx.arc(dx, dy, lerp(6.5, 15, pick), 0, 6.2832);
          ctx.fill();
          ctx.restore();
          const ph = ((t - 2.8) % 1.3) / 1.3;
          ctx.strokeStyle = rgba([243, 200, 120], 0.6 * (1 - ph) * pick);
          ctx.lineWidth = 1.5;
          ctx.beginPath();
          ctx.arc(dx, dy, 15 + ph * 34, 0, 6.2832);
          ctx.stroke();
        }
      } else {
        ctx.fillStyle = rgba([95, 212, 232], ap * lvl * (1 - 0.35 * pick));
        ctx.beginPath();
        ctx.arc(dx, dy, 6.5, 0, 6.2832);
        ctx.fill();
      }
    }
    if (pick > 0 && dotPos && head) {
      const ck = E.inOut(prog(t, 3.0, 0.7));
      const a = head, b = dotPos;
      ctx.save();
      ctx.strokeStyle = 'rgba(243,200,120,0.75)';
      ctx.lineWidth = 1.6;
      ctx.setLineDash([3, 7]);
      ctx.beginPath();
      ctx.moveTo(a[0], a[1]);
      const n = Math.max(2, Math.floor(40 * ck));
      for (let s = 1; s <= n; s++) {
        const q = s / 40, r = 1 - q;
        const c1 = [a[0] + 150, a[1] - 160], c2 = [b[0] - 200, b[1] + 60];
        ctx.lineTo(r * r * r * a[0] + 3 * r * r * q * c1[0] + 3 * r * q * q * c2[0] + q * q * q * b[0],
          r * r * r * a[1] + 3 * r * r * q * c1[1] + 3 * r * q * q * c2[1] + q * q * q * b[1]);
      }
      ctx.stroke();
      ctx.restore();
      const lk2 = E.out(prog(t, 3.4, 0.6));
      ctx.font = '300 22px SansSC';
      ctx.fillStyle = rgba([251, 243, 228], lk2);
      ctx.textAlign = 'left';
      ctx.fillText('小宇（化名）', b[0] + 34, b[1] - 4);
      ctx.font = '300 17px SansSC';
      ctx.fillStyle = rgba([233, 238, 242], 0.7 * lk2);
      ctx.fillText('第 7 课 · 86 分', b[0] + 34, b[1] + 24);
    }
    ctx.restore();
    css(S7.tag, { o: tagIn(t, 0.2, 5.5), x: (1 - E.out(prog(t, 0.2, 0.8))) * -16 });
    S7.cap.render(t);
    setFade(0);
  });

  // ============================================================ s08 from a classroom to a city
  const S8 = {};
  def('s08', 6, root => {
    const pts = [];
    for (let i = 0; pts.length < 66 && i < 6000; i++) {
      const a = rnd(i, 21) * 6.2832, rr = Math.sqrt(rnd(i, 22));
      const x = 960 + Math.cos(a) * rr * 650;
      const y = 330 + Math.sin(a) * rr * 150 * (1 - 0.22 * Math.cos(a * 2));
      if (pts.every(p => Math.hypot(p.x - x, p.y - y) > 58)) pts.push({ x, y });
    }
    const origin = pts.reduce((m, p) => (p.x < m.x ? p : m), pts[0]);
    origin.x -= 0;
    const order = pts.slice().sort((p, q) => Math.hypot(p.x - origin.x, p.y - origin.y) - Math.hypot(q.x - origin.x, q.y - origin.y));
    const dmax = Math.hypot(order[order.length - 1].x - origin.x, order[order.length - 1].y - origin.y);
    order.forEach((p, i) => {
      p.T = 0.5 + 3.0 * Math.pow(Math.hypot(p.x - origin.x, p.y - origin.y) / dmax, 0.9);
      if (i > 0) {
        let best = order[0], bd = 1e9;
        for (let j = 0; j < i; j++) {
          const d = Math.hypot(order[j].x - p.x, order[j].y - p.y);
          if (d < bd) { bd = d; best = order[j]; }
        }
        p.parent = best;
      }
    });
    S8.pts = order;
    S8.origin = origin;

    const world = el('div', 'world', root);
    S8.world = world;
    S8.p1 = panel(world, 'overview', 470);
    S8.p2 = panel(world, 'exam', 540);
    S8.p3 = panel(world, 'research', 540);
    S8.l1 = label(world, '平台概览', 470, 470 * UI.overview.h / UI.overview.w);
    S8.l2 = label(world, '区域抽测', 540, 540 * UI.exam.h / UI.exam.w);
    S8.l3 = label(world, '教研活动', 540, 540 * UI.research.h / UI.research.w);
    S8.cnt = stat(root, 1560, 186, '所学校', '区域抽测 · 教研协同');
    S8.cap = new Caption(root, { text: '从一间教室，到一座城。', x: W / 2, y: 846, size: 54, t0: 1.2, t1: 5.4, hold: 0.5 });
  }, t => {
    fillBg(ctx, '#06141d', '#03060a');
    softLight(ctx, 520, 330, 900, [50, 150, 180], 0.14);
    softLight(ctx, 1400, 700, 800, [40, 150, 130], 0.08);
    const k = clamp(t / 6), sc = lerp(1.0, 1.05, E.sine(k));
    ctx.save();
    ctx.translate(W / 2, 330);
    ctx.scale(sc, sc);
    ctx.translate(-W / 2, -330);
    ctx.globalCompositeOperation = 'lighter';
    for (const p of S8.pts) {
      const kk = E.out(prog(t, p.T, 0.55));
      if (kk <= 0) continue;
      if (p.parent) {
        const a = p.parent;
        ctx.strokeStyle = rgba([110, 225, 235], 0.34 * kk);
        ctx.lineWidth = 1.1;
        ctx.beginPath();
        ctx.moveTo(a.x, a.y);
        ctx.lineTo(lerp(a.x, p.x, kk), lerp(a.y, p.y, kk));
        ctx.stroke();
      }
    }
    for (const p of S8.pts) {
      const kk = E.out(prog(t, p.T, 0.55));
      if (kk <= 0) continue;
      const isOrigin = p === S8.origin;
      const pop = 1 + 0.8 * Math.sin(clamp(prog(t, p.T, 0.6)) * Math.PI);
      const g = ctx.createRadialGradient(p.x, p.y, 0, p.x, p.y, (isOrigin ? 34 : 20) * pop);
      g.addColorStop(0, rgba(isOrigin ? [243, 200, 120] : [150, 240, 245], 0.95 * kk));
      g.addColorStop(0.25, rgba(isOrigin ? [243, 200, 120] : [95, 212, 232], 0.55 * kk));
      g.addColorStop(1, 'rgba(95,212,232,0)');
      ctx.fillStyle = g;
      ctx.beginPath();
      ctx.arc(p.x, p.y, (isOrigin ? 34 : 20) * pop, 0, 6.2832);
      ctx.fill();
    }
    ctx.globalCompositeOperation = 'source-over';
    const oa = E.out(prog(t, 0.3, 0.7)) * (1 - E.inOut(prog(t, 2.6, 0.8)));
    ctx.font = '300 19px SansSC';
    ctx.fillStyle = rgba([243, 200, 120], oa);
    ctx.textAlign = 'center';
    ctx.fillText('一间教室', S8.origin.x, S8.origin.y + 52);
    ctx.restore();
    drawDust(ctx, t, { n: 100, alpha: 0.22, seed: 8 });
    vignette(ctx, 0.62);

    css(S8.world, { ry: lerp(-2, 2, k) });
    const place = (p, l, x, cy, w, name, t0) => {
      const a = E.out(prog(t, t0, 1.0));
      const h = w * UI[name].h / UI[name].w;
      const y = cy + (1 - a) * 70;
      css(p, { x: x - w / 2, y: y - h / 2, z: lerp(-260, 0, a), o: a, blur: (1 - a) * 8 });
      css(l, { x: x - w / 2, y: y - h / 2 - 46, z: lerp(-260, 0, a), o: a * 0.85 });
    };
    place(S8.p1, S8.l1, 405, 664, 470, 'overview', 2.2);
    place(S8.p2, S8.l2, 960, 664, 540, 'exam', 2.6);
    place(S8.p3, S8.l3, 1550, 664, 540, 'research', 3.0);

    const lit = S8.pts.filter(p => t >= p.T).length;
    const ca = E.out(prog(t, 0.4, 0.8));
    S8.cnt.v.textContent = String(lit);
    css(S8.cnt.root, { o: ca, x: (1 - ca) * 20 });
    S8.cap.render(t);
    setFade(0);
  });

  // ============================================================ s09 being seen
  const S9 = {};
  const BOKEH = Array.from({ length: 34 }, (_, i) => ({
    x: rnd(i, 41) * W, y: rnd(i, 42) * H, r: 40 + rnd(i, 43) * 120,
    a: 0.04 + rnd(i, 44) * 0.09, sp: 0.2 + rnd(i, 45) * 0.8, c: rnd(i, 46),
  }));
  def('s09', 8, root => {
    S9.card = el('div', 'scard', root,
      '<div class="nm">小宇<small>化名</small></div><div class="mt">五年级 · 第 14 课 · 打字</div><div class="up">本学期</div>' +
      '<div class="sc"><span class="a">62</span><small>→</small><span class="b">86</span><em>字/分</em></div>' +
      '<svg width="190" height="76" viewBox="0 0 190 76"><path class="spark" d="M4 66 C 40 62, 60 54, 86 50 S 140 34, 186 10" fill="none" stroke="#f3c878" stroke-width="3" stroke-linecap="round"/><circle class="sp" cx="186" cy="10" r="5" fill="#fff3d6"/></svg>');
    S9.spark = S9.card.querySelector('.spark');
    S9.spark.style.strokeDasharray = '240';
    S9.sp = S9.card.querySelector('.sp');
    S9.a = S9.card.querySelector('.a');
    S9.b = S9.card.querySelector('.b');
    S9.cap = new Caption(root, { text: '我们做的不是系统，是被看见。', x: W / 2, y: 716, size: 72, t0: 1.6, t1: 7.0, hold: 0.7, stagger: 0.075 });
  }, t => {
    fillBg(ctx, '#0b0706', '#170d08');
    softLight(ctx, W / 2, 420, 900, [230, 150, 70], 0.16 * E.inOut(prog(t, 0, 2)));
    ctx.save();
    ctx.globalCompositeOperation = 'lighter';
    for (const b of BOKEH) {
      const x = b.x + Math.sin(t * 0.16 * b.sp + b.r) * 40;
      const y = b.y + Math.cos(t * 0.13 * b.sp + b.x) * 30 - t * 5 * b.sp;
      const col = b.c < 0.6 ? [243, 190, 110] : b.c < 0.85 ? [240, 140, 80] : [90, 200, 205];
      const g = ctx.createRadialGradient(x, y, 0, x, y, b.r);
      g.addColorStop(0, rgba(col, b.a));
      g.addColorStop(0.7, rgba(col, b.a * 0.6));
      g.addColorStop(1, rgba(col, 0));
      ctx.fillStyle = g;
      ctx.beginPath();
      ctx.arc(x, y, b.r, 0, 6.2832);
      ctx.fill();
    }
    // the single point that is noticed
    const d = E.out(prog(t, 0.2, 0.8));
    const grow = E.inOut(prog(t, 1.0, 0.9));
    if (grow < 1) {
      ctx.shadowColor = 'rgba(243,200,120,0.95)';
      ctx.shadowBlur = 40;
      ctx.fillStyle = rgba([255, 240, 205], d * (1 - grow));
      ctx.beginPath();
      ctx.arc(W / 2, 400, 7 + 3 * Math.sin(t * 3), 0, 6.2832);
      ctx.fill();
      ctx.shadowBlur = 0;
      for (let i = 0; i < 3; i++) {
        const ph = ((((t * 0.55 + i / 3) % 1) + 1) % 1);
        ctx.strokeStyle = rgba([243, 200, 120], 0.45 * (1 - ph) * d * (1 - grow));
        ctx.lineWidth = 1.5;
        ctx.beginPath();
        ctx.arc(W / 2, 400, 12 + ph * 120, 0, 6.2832);
        ctx.stroke();
      }
    }
    ctx.restore();
    drawSilhouette(ctx, { x: 1660, y: 1120, s: 1.08, blur: 8, rim: [243, 200, 120], rimA: 0.30 });
    drawDust(ctx, t, { n: 120, alpha: 0.3, seed: 9, color: [255, 220, 170] });
    vignette(ctx, 0.7);

    const ck = E.out(prog(t, 1.2, 1.1));
    css(S9.card, { x: W / 2 - 280, y: 400 - 125 + (1 - ck) * 24, s: 0.86 + 0.14 * ck, o: ck, blur: (1 - ck) * 10 });
    const sk = E.inOut(prog(t, 2.3, 1.4));
    S9.spark.style.strokeDashoffset = (240 * (1 - sk)).toFixed(2);
    S9.sp.style.opacity = E.out(prog(t, 3.6, 0.4)).toFixed(3);
    S9.a.textContent = '62';
    S9.b.textContent = String(Math.round(lerp(62, 86, sk)));
    S9.cap.render(t);
    setFade(0);
  });

  // ============================================================ s10 end card
  const S10 = {};
  def('s10', 8, root => {
    S10.title = new Caption(root, { text: '信息科技学业测评平台', x: W / 2, y: 632, size: 66, t0: 0.9, t1: 7.4, hold: 0.6, stagger: 0.07 });
    S10.rule = el('div', 'end-rule', root);
    S10.rule.style.top = '752px';
    S10.tag = new Caption(root, { text: '让每一次练习，都有回响。', x: W / 2, y: 782, size: 30, t0: 4.1, t1: 7.4, hold: 0.6, stagger: 0.06 });
    S10.url = el('div', 'end-url', root, 'http://xxkj.xsedu.net.cn/');
    S10.url.style.top = '862px';
  }, t => {
    drawSea(ctx, t, { horizon: 690, glow: 0.8 + 0.2 * E.inOut(prog(t, 0, 2)) });
    const a = E.inOut(prog(t, 0, 1.4));
    drawLogo(ctx, { x: W / 2, y: 372 + (1 - a) * 14, size: 350, outline: 0, fill: a, sweep: t > 1.2 && t < 2.6 ? E.sine(prog(t, 1.2, 1.4)) : -1, alpha: 1 });
    softLight(ctx, W / 2, 372, 560, [90, 220, 215], 0.10 * a);
    drawDust(ctx, t, { n: 110, alpha: 0.28, seed: 10, color: [190, 245, 240] });
    vignette(ctx, 0.72);
    S10.title.render(t);
    const rk = E.out(prog(t, 3.8, 0.9));
    S10.rule.style.opacity = rk.toFixed(3);
    S10.rule.style.transform = `scaleX(${rk.toFixed(4)})`;
    S10.tag.render(t);
    const uk = E.out(prog(t, 5.4, 0.9));
    S10.url.style.opacity = (uk * 0.98).toFixed(3);
    S10.url.style.transform = `translateY(${((1 - uk) * 10).toFixed(2)}px)`;
    setFade(E.inOut(prog(t, 6.9, 1.0)));
  });

  // ============================================================ film API
  const UI_SRC = {
    teacher: '../assets/ui/ui_teacher.png',
    books: '../assets/ui/ui_books.png',
    overview: '../assets/ui/ui_overview.png',
    exam: '../assets/ui/ui_exam.png',
    research: '../assets/ui/ui_research.png',
  };
  const load = src => new Promise((resolve, reject) => {
    const im = new Image();
    im.onload = () => resolve(im);
    im.onerror = () => reject(new Error('failed to load ' + src));
    im.src = src;
  });

  const dpr = Math.max(1, window.devicePixelRatio || 1);
  if (dpr !== 1) {
    canvas.width = Math.round(W * dpr);
    canvas.height = Math.round(H * dpr);
  }
  window.FILM = {
    shots: SHOTS,
    ready: (async () => {
      const names = Object.keys(UI_SRC);
      const [logo, ...imgs] = await Promise.all([load('../assets/logo/logo.png'), ...names.map(n => load(UI_SRC[n]))]);
      assets.logo = logo;
      assets.logoPaths = window.LOGO_PATHS.paths;
      names.forEach((n, i) => { UI[n] = { src: UI_SRC[n], w: imgs[i].naturalWidth, h: imgs[i].naturalHeight }; });
      await Promise.all(['300 20px SansSC', '400 20px SansSC', '300 20px SerifSC', '200 20px SerifSC'].map(f => document.fonts.load(f, '信息科技')));
      await document.fonts.ready;
      for (const id of Object.keys(SHOTS)) {
        const s = SHOTS[id];
        s.root = el('div', 'shot', ui);
        s.init(s.root);
      }
      return true;
    })(),
    render(id, t) {
      for (const k of Object.keys(SHOTS)) SHOTS[k].root.style.display = k === id ? 'block' : 'none';
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.globalAlpha = 1;
      ctx.globalCompositeOperation = 'source-over';
      ctx.filter = 'none';
      ctx.shadowBlur = 0;
      ctx.shadowColor = 'rgba(0,0,0,0)';
      SHOTS[id].render(t);
    },
  };
})();
