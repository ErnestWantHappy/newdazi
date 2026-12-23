import * as THREE from 'three';

function roundRect(ctx, x, y, w, h, r) {
  ctx.beginPath();
  ctx.moveTo(x + r, y);
  ctx.lineTo(x + w - r, y);
  ctx.quadraticCurveTo(x + w, y, x + w, y + r);
  ctx.lineTo(x + w, y + h - r);
  ctx.quadraticCurveTo(x + w, y + h, x + w - r, y + h);
  ctx.lineTo(x + r, y + h);
  ctx.quadraticCurveTo(x, y + h, x, y + h - r);
  ctx.lineTo(x, y + r);
  ctx.quadraticCurveTo(x, y, x + r, y);
  ctx.closePath();
}

function clamp01(v) { return Math.min(1, Math.max(0, v)); }

/**
 * 3D 透明代码棱镜纹理：逐行动态键入真实学生高分 Python 源码 + 真实本地运行 stdout
 */
export function createRealPythonPrismUI(pyWork, anisotropy = 16) {
  const W = 2048;
  const H = 1200;
  const canvas = document.createElement('canvas');
  canvas.width = W;
  canvas.height = H;
  const ctx = canvas.getContext('2d');
  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.anisotropy = anisotropy;

  const codeLines = (pyWork?.code || "print('Hello')").split('\n').slice(0, 14);
  const stdoutLines = (pyWork?.stdout || '').split('\n').slice(0, 4);
  const title = pyWork?.title || '真实学生 Python 编程作品';
  const passed = pyWork?.passed || 5;
  const total = pyWork?.total || 5;

  function update(localT, startT = 7.0) {
    const dt = Math.max(0, localT - startT);
    ctx.clearRect(0, 0, W, H);

    // 半透明深邃玻璃棱镜底面
    ctx.fillStyle = 'rgba(10, 17, 30, 0.92)';
    roundRect(ctx, 16, 16, W - 32, H - 32, 30);
    ctx.fill();
    ctx.strokeStyle = 'rgba(92, 178, 255, 0.42)';
    ctx.lineWidth = 3;
    roundRect(ctx, 16, 16, W - 32, H - 32, 30);
    ctx.stroke();

    // 顶栏
    ctx.fillStyle = 'rgba(22, 34, 54, 0.95)';
    roundRect(ctx, 18, 18, W - 36, 92, 26);
    ctx.fill();
    ctx.fillStyle = '#8CC8FF';
    ctx.font = '500 28px PromoSans, "Microsoft YaHei", sans-serif';
    ctx.fillText(`真实学生源码（已脱敏）· ${title}`, 58, 74);

    // 通过徽章（在键入完成后亮起）
    const totalChars = codeLines.reduce((s, l) => s + l.length, 0);
    const typeP = clamp01(dt / 4.2);
    let quota = Math.floor(typeP * totalChars);

    if (dt > 4.6) {
      ctx.fillStyle = 'rgba(48, 176, 143, 0.22)';
      roundRect(ctx, W - 460, 34, 404, 56, 28);
      ctx.fill();
      ctx.strokeStyle = '#38D6B0';
      ctx.lineWidth = 2;
      roundRect(ctx, W - 460, 34, 404, 56, 28);
      ctx.stroke();
      ctx.fillStyle = '#62F0C8';
      ctx.font = '600 24px PromoSans, sans-serif';
      ctx.fillText(`✓ 规则判题通过 (${passed}/${total})`, W - 420, 71);
    }

    // 逐行代码着色与键入
    ctx.font = '400 32px Consolas, "Courier New", monospace';
    codeLines.forEach((ln, idx) => {
      const y = 178 + idx * 52;
      ctx.fillStyle = '#566A86';
      ctx.fillText(String(idx + 1).padStart(2, ' '), 54, y);

      if (quota <= 0) return;
      const shown = ln.slice(0, quota);
      quota -= shown.length;

      // 简易语法高亮：注释绿、关键字蓝紫、其余亮白
      if (shown.trim().startsWith('#')) ctx.fillStyle = '#6A9955';
      else if (/^\s*(def |for |if |elif |else:|while |return |import )/.test(shown)) ctx.fillStyle = '#82C6FF';
      else ctx.fillStyle = '#EAF2FC';
      ctx.fillText(shown, 128, y);
    });

    // 实跑真实终端输出框
    ctx.fillStyle = 'rgba(6, 10, 18, 0.94)';
    roundRect(ctx, 48, H - 280, W - 96, 230, 18);
    ctx.fill();
    ctx.strokeStyle = 'rgba(72, 128, 196, 0.35)';
    ctx.lineWidth = 2;
    roundRect(ctx, 48, H - 280, W - 96, 230, 18);
    ctx.stroke();

    ctx.fillStyle = '#6E89AA';
    ctx.font = '500 22px PromoSans, sans-serif';
    ctx.fillText('REAL EXECUTION OUTPUT · 本地实跑真实结果', 82, H - 234);

    ctx.font = '400 30px Consolas, monospace';
    if (dt > 4.25) {
      ctx.fillStyle = '#409EFF';
      ctx.fillText('>>> python main.py', 82, H - 178);
    }
    if (dt > 4.65) {
      ctx.fillStyle = '#5BF0C4';
      stdoutLines.forEach((ol, i) => {
        ctx.fillText(ol.slice(0, 78), 82, H - 126 + i * 42);
      });
    }

    tex.needsUpdate = true;
  }

  update(11.5, 7.0);
  return { texture: tex, update };
}

/**
 * 脱敏教师反馈全息微刻纹理（无边框卡片感，悬浮空中光纹字）
 */
export function createFeedbackHoloTexture(text, subText, anisotropy = 16) {
  const c = document.createElement('canvas');
  c.width = 1024;
  c.height = 256;
  const ctx = c.getContext('2d');
  ctx.clearRect(0, 0, 1024, 256);

  ctx.fillStyle = 'rgba(255, 206, 114, 0.95)';
  ctx.fillRect(28, 42, 6, 148);

  ctx.fillStyle = 'rgba(255, 224, 158, 0.88)';
  ctx.font = '400 24px PromoSans, "Microsoft YaHei", sans-serif';
  ctx.fillText(subText, 56, 74);

  ctx.fillStyle = '#FFFFFF';
  ctx.font = '300 44px PromoSerif, "Microsoft YaHei", sans-serif';
  ctx.fillText(text, 56, 152);

  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.anisotropy = anisotropy;
  return tex;
}
