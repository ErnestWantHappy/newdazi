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
function easeOut(v) { const x = clamp01(v); return 1 - Math.pow(1 - x, 3); }

function makeDynamicCanvas(anisotropy = 16, W = 2400, H = 1350) {
  const canvas = document.createElement('canvas');
  canvas.width = W;
  canvas.height = H;
  const ctx = canvas.getContext('2d');
  const tex = new THREE.CanvasTexture(canvas);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.anisotropy = anisotropy;
  tex.minFilter = THREE.LinearMipmapLinearFilter;
  tex.magFilter = THREE.LinearFilter;
  return { canvas, ctx, tex, W, H };
}

/**
 * Shot 02：平台总览启幕屏（教 · 学 · 练 · 评 · 研 五维微光点亮）
 */
export function createPlatformAwakenUI({ uiOverviewImg, logoImg, anisotropy = 16 } = {}) {
  const { ctx, tex, W, H } = makeDynamicCanvas(anisotropy);
  const modules = [
    ['教', '16 册电子教材 · 课程设计', '#2B7DE9'],
    ['学', '小学全 8 册智能学伴', '#1EA896'],
    ['练', '四维测评 · Python 交互', '#626CE6'],
    ['评', '作品高清预览 · 学情洞察', '#D49A3A'],
    ['研', '区域抽测 · 教研协同', '#2590C8'],
  ];

  function update(localT) {
    ctx.fillStyle = '#0B1322';
    ctx.fillRect(0, 0, W, H);

    if (uiOverviewImg) {
      ctx.save();
      ctx.globalAlpha = 0.22 + 0.14 * easeOut(localT / 3.0);
      ctx.drawImage(uiOverviewImg, 0, 0, W, H);
      ctx.restore();
    }

    // 柔和深蓝玻璃遮罩保证前景卡片极高可读性
    const grad = ctx.createLinearGradient(0, 0, W, H);
    grad.addColorStop(0, 'rgba(10, 18, 34, 0.86)');
    grad.addColorStop(1, 'rgba(14, 28, 48, 0.80)');
    ctx.fillStyle = grad;
    ctx.fillRect(0, 0, W, H);

    // 居中 Logo 与平台标题
    const logoP = easeOut((localT - 0.3) / 1.4);
    ctx.save();
    ctx.globalAlpha = logoP;
    if (logoImg) {
      ctx.drawImage(logoImg, W * 0.5 - 110, 175 - (1 - logoP) * 20, 220, 220);
    }
    ctx.fillStyle = '#F5F9FF';
    ctx.font = '400 62px PromoSerif, "Microsoft YaHei", sans-serif';
    const title = '信息科技学业测评平台';
    ctx.fillText(title, (W - ctx.measureText(title).width) * 0.5, 480);
    ctx.fillStyle = '#89B8F0';
    ctx.font = '300 28px PromoSans, "Microsoft YaHei", sans-serif';
    const sub = '教学 · 学习 · 实践 · 评价 · 教研一体化';
    ctx.fillText(sub, (W - ctx.measureText(sub).width) * 0.5, 540);
    ctx.restore();

    // 五大模块卡片依次点亮
    modules.forEach(([ch, desc, col], idx) => {
      const p = easeOut((localT - (1.0 + idx * 0.45)) / 0.9);
      if (p <= 0.01) return;
      const cx = 130 + idx * 436;
      const cy = 680 + (1 - p) * 28;
      ctx.save();
      ctx.globalAlpha = p;
      ctx.fillStyle = 'rgba(22, 36, 58, 0.90)';
      roundRect(ctx, cx, cy, 396, 390, 24);
      ctx.fill();
      ctx.strokeStyle = col;
      ctx.lineWidth = 2.5;
      roundRect(ctx, cx, cy, 396, 390, 24);
      ctx.stroke();

      ctx.fillStyle = col;
      ctx.beginPath();
      ctx.arc(cx + 198, cy + 128, 56, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = '#FFFFFF';
      ctx.font = '600 48px PromoSerif, sans-serif';
      const cw = ctx.measureText(ch).width;
      ctx.fillText(ch, cx + 198 - cw * 0.5, cy + 146);

      ctx.fillStyle = '#E6EFFA';
      ctx.font = '500 25px PromoSans, sans-serif';
      const dw = ctx.measureText(desc).width;
      ctx.fillText(desc, cx + 198 - dw * 0.5, cy + 278);
      ctx.restore();
    });

    tex.needsUpdate = true;
  }

  update(3.0);
  return { texture: tex, update };
}

/**
 * Shot 03：电子教材原页选字 + 智能学伴（支持划词扫过 & 探究步骤逐一高亮）
 */
export function createTextbookLiveUI({ uiBooksImg, anisotropy = 16 } = {}) {
  const { ctx, tex, W, H } = makeDynamicCanvas(anisotropy);

  function update(localT) {
    ctx.fillStyle = '#F4F7FB';
    ctx.fillRect(0, 0, W, H);

    ctx.fillStyle = '#FFFFFF';
    ctx.fillRect(0, 0, W, 92);
    ctx.fillStyle = '#E6ECF4';
    ctx.fillRect(0, 91, W, 2);

    ctx.fillStyle = '#2B7DE9';
    roundRect(ctx, 48, 26, 40, 40, 10);
    ctx.fill();
    ctx.fillStyle = '#FFFFFF';
    ctx.font = '600 22px PromoSans, sans-serif';
    ctx.fillText('IT', 58, 54);
    ctx.fillStyle = '#182433';
    ctx.font = '500 28px PromoSans, sans-serif';
    ctx.fillText('电子教材与教学资源', 108, 56);

    const pillGrad = ctx.createLinearGradient(1740, 20, 2110, 72);
    pillGrad.addColorStop(0, '#1D7AFC');
    pillGrad.addColorStop(1, '#28B8A6');
    ctx.fillStyle = pillGrad;
    roundRect(ctx, 1740, 20, 350, 52, 26);
    ctx.fill();
    ctx.fillStyle = '#FFFFFF';
    ctx.font = '500 23px PromoSans, sans-serif';
    ctx.fillText('✦ 打开本课智能学伴', 1796, 54);

    ctx.fillStyle = '#EEF4FC';
    roundRect(ctx, 2116, 24, 236, 44, 22);
    ctx.fill();
    ctx.fillStyle = '#2B6CB0';
    ctx.font = '400 20px PromoSans, sans-serif';
    ctx.fillText('全 8 册 · 144 课接通', 2144, 53);

    ctx.save();
    ctx.shadowColor = 'rgba(20, 42, 74, 0.10)';
    ctx.shadowBlur = 36;
    ctx.shadowOffsetY = 12;
    ctx.fillStyle = '#FFFFFF';
    roundRect(ctx, 52, 128, 1460, 1168, 22);
    ctx.fill();
    ctx.restore();

    ctx.fillStyle = '#EBF3FE';
    roundRect(ctx, 102, 174, 210, 40, 20);
    ctx.fill();
    ctx.fillStyle = '#1E6CE0';
    ctx.font = '500 20px PromoSans, sans-serif';
    ctx.fillText('五年级上册 · 第14课', 120, 201);

    ctx.fillStyle = '#142235';
    ctx.font = '600 46px PromoSerif, sans-serif';
    ctx.fillText('模型的建立与抽象表达', 102, 282);

    ctx.fillStyle = '#4A5B70';
    ctx.font = '400 26px PromoSans, sans-serif';
    ctx.fillText('在解决复杂问题时，我们需要先忽略次要细节，提取影响结果的核心要素，', 102, 354);

    // 动态划词高亮条从左到右平滑展开
    const selP = easeOut((localT - 0.5) / 1.6);
    ctx.fillStyle = 'rgba(43, 125, 233, 0.17)';
    ctx.fillRect(102, 376, 860 * selP, 42);
    ctx.fillStyle = selP > 0.2 ? '#0F4DA8' : '#4A5B70';
    ctx.fillText('用图形、符号或数学关系把客观事物简化为可计算的“模型”。', 102, 406);

    const tipP = easeOut((localT - 2.0) / 0.6);
    if (tipP > 0.01) {
      ctx.save();
      ctx.globalAlpha = tipP;
      ctx.shadowColor = 'rgba(18, 36, 62, 0.18)';
      ctx.shadowBlur = 18;
      ctx.fillStyle = '#19293D';
      roundRect(ctx, 420, 322 + (1 - tipP) * 8, 310, 48, 12);
      ctx.fill();
      ctx.fillStyle = '#FFFFFF';
      ctx.font = '400 20px PromoSans, sans-serif';
      ctx.fillText('复制选字   |   加入本课教学设计', 446, 353 + (1 - tipP) * 8);
      ctx.restore();
    }

    if (uiBooksImg) {
      ctx.save();
      roundRect(ctx, 102, 466, 1360, 500, 16);
      ctx.clip();
      ctx.drawImage(uiBooksImg, 102, 466, 1360, 500);
      ctx.restore();
      ctx.strokeStyle = '#E1E8F2';
      ctx.lineWidth = 2;
      roundRect(ctx, 102, 466, 1360, 500, 16);
      ctx.stroke();
    }

    const stats = [
      ['16 册', '中小学全套电子教材'],
      ['1,840 页', '原页可检索可选字'],
      ['327 课例', '1,050 份精品教学资源'],
      ['83 款', '学科内置教学工具'],
    ];
    stats.forEach(([num, lbl], idx) => {
      const sx = 102 + idx * 345;
      ctx.fillStyle = '#F6F9FD';
      roundRect(ctx, sx, 1004, 322, 232, 16);
      ctx.fill();
      ctx.strokeStyle = '#E3EBF5';
      ctx.lineWidth = 1.5;
      roundRect(ctx, sx, 1004, 322, 232, 16);
      ctx.stroke();
      ctx.fillStyle = idx % 2 === 0 ? '#1D7AFC' : '#1BA895';
      ctx.font = '600 50px PromoSans, sans-serif';
      ctx.fillText(num, sx + 32, 1110);
      ctx.fillStyle = '#53657B';
      ctx.font = '400 23px PromoSans, sans-serif';
      ctx.fillText(lbl, sx + 32, 1168);
    });

    ctx.save();
    ctx.shadowColor = 'rgba(20, 48, 90, 0.12)';
    ctx.shadowBlur = 40;
    ctx.shadowOffsetY = 14;
    ctx.fillStyle = '#FFFFFF';
    roundRect(ctx, 1554, 128, 794, 1168, 22);
    ctx.fill();
    ctx.restore();

    const cardHeadGrad = ctx.createLinearGradient(1554, 128, 2348, 330);
    cardHeadGrad.addColorStop(0, '#1863D6');
    cardHeadGrad.addColorStop(1, '#20A49D');
    ctx.save();
    roundRect(ctx, 1554, 128, 794, 210, 22);
    ctx.clip();
    ctx.fillStyle = cardHeadGrad;
    ctx.fillRect(1554, 128, 794, 210);
    ctx.restore();

    ctx.fillStyle = 'rgba(255,255,255,0.85)';
    ctx.font = '400 22px PromoSans, sans-serif';
    ctx.fillText('AI COMPANION · 全校小学已开启', 1604, 192);
    ctx.fillStyle = '#FFFFFF';
    ctx.font = '600 40px PromoSans, sans-serif';
    ctx.fillText('小学信息智能学伴', 1604, 254);
    ctx.fillStyle = 'rgba(255,255,255,0.88)';
    ctx.font = '400 22px PromoSans, sans-serif';
    ctx.fillText('三上 ～ 六下 · 备课预览 & 课堂看板双实例隔离', 1604, 302);

    const steps = [
      ['01  情境导入', '从校园生活现象出发，提出可探究的建模问题', '#2B7DE9'],
      ['02  自主探究', '拖动变量与参数，实时观察模型变化曲线', '#1EA896'],
      ['03  思维对话', '分步提示引导思考，不直接泄露标准答案', '#D49A3A'],
      ['04  课堂分享', '同源反代秒级进入，支持全班同步教学节奏', '#5B6BE1'],
    ];
    const activeIdx = Math.min(3, Math.floor(Math.max(0, localT - 2.4) / 1.1));
    steps.forEach(([t, d, dot], i) => {
      const sy = 382 + i * 195;
      const isAct = i === activeIdx && localT > 2.4;
      ctx.fillStyle = isAct ? '#EDF5FF' : '#F7FAFE';
      roundRect(ctx, 1604, sy, 694, 166, 16);
      ctx.fill();
      if (isAct) {
        ctx.strokeStyle = dot;
        ctx.lineWidth = 2.5;
        roundRect(ctx, 1604, sy, 694, 166, 16);
        ctx.stroke();
      }
      ctx.fillStyle = dot;
      ctx.beginPath();
      ctx.arc(1646, sy + 54, 10, 0, Math.PI * 2);
      ctx.fill();
      ctx.fillStyle = '#182638';
      ctx.font = '600 28px PromoSans, sans-serif';
      ctx.fillText(t, 1676, sy + 64);
      ctx.fillStyle = '#586A80';
      ctx.font = '400 23px PromoSans, sans-serif';
      ctx.fillText(d, 1676, sy + 118);
    });

    ctx.fillStyle = '#8FA0B5';
    ctx.font = '400 19px PromoSans, sans-serif';
    ctx.fillText('界面为平台真实能力演示视图 · 2026.12', 1604, 1252);
    tex.needsUpdate = true;
  }

  update(3.8);
  return { texture: tex, update };
}

/**
 * Shot 04：学生端多维测评 + 嵌入式打字实时榜平滑跃升（全化名演示数据）
 */
export function createClassroomTypingLiveUI({ anisotropy = 16 } = {}) {
  const { ctx, tex, W, H } = makeDynamicCanvas(anisotropy);
  const fullSentence = 'Information technology helps us observe, model, and create.';

  function update(localT) {
    ctx.fillStyle = '#F3F7FC';
    ctx.fillRect(0, 0, W, H);

    // 顶部四维任务导航条
    ctx.fillStyle = '#FFFFFF';
    ctx.fillRect(0, 0, W, 112);
    const tabs = ['1 选择题 · 已完成', '2 判断题 · 已完成', '3 操作题 · 待提交', '4 打字练习 · 进行中'];
    tabs.forEach((lbl, idx) => {
      const tx = 60 + idx * 460;
      const isAct = idx === 3 || (localT < 1.2 && idx === Math.floor(localT * 3));
      ctx.fillStyle = isAct ? '#1D7AFC' : '#F1F5FA';
      roundRect(ctx, tx, 26, 430, 60, 14);
      ctx.fill();
      ctx.fillStyle = isAct ? '#FFFFFF' : '#4A5B70';
      ctx.font = '500 24px PromoSans, sans-serif';
      ctx.fillText(lbl, tx + 32, 65);
    });

    // 左侧统计栏 + 嵌入式打字实时榜（严格还原 1.30.126 嵌入统计栏设计，不遮挡作答区）
    ctx.fillStyle = '#FFFFFF';
    roundRect(ctx, 56, 148, 620, 1146, 22);
    ctx.fill();

    const speed = Math.round(62 + easeOut((localT - 0.5) / 5.5) * 24);
    ctx.fillStyle = '#60738A';
    ctx.font = '400 24px PromoSans, sans-serif';
    ctx.fillText('实时打字速度', 102, 212);
    ctx.fillStyle = '#1D7AFC';
    ctx.font = '600 84px PromoSans, sans-serif';
    ctx.fillText(`${speed}`, 102, 312);
    ctx.font = '400 28px PromoSans, sans-serif';
    ctx.fillStyle = '#53657B';
    ctx.fillText('字 / 分 · 准确率 98.5%', 224, 306);

    // 绿钮：提交打字成绩
    ctx.fillStyle = '#1EA896';
    roundRect(ctx, 102, 354, 528, 72, 16);
    ctx.fill();
    ctx.fillStyle = '#FFFFFF';
    ctx.font = '500 28px PromoSans, sans-serif';
    ctx.fillText('提交打字成绩', 284, 400);

    // 统计栏下方嵌入打字实时榜（全化名 + 平滑超车）
    ctx.fillStyle = '#F7FAFE';
    roundRect(ctx, 102, 464, 528, 780, 18);
    ctx.fill();
    ctx.strokeStyle = '#E1EAF4';
    ctx.lineWidth = 2;
    roundRect(ctx, 102, 464, 528, 780, 18);
    ctx.stroke();

    ctx.fillStyle = '#162538';
    ctx.font = '600 28px PromoSans, sans-serif';
    ctx.fillText('课堂打字实时榜', 136, 520);
    ctx.fillStyle = '#6B7F99';
    ctx.font = '400 20px PromoSans, sans-serif';
    ctx.fillText('演示数据（全化名）· 嵌于统计栏不遮挡题目', 136, 558);

    // 小宇从第 3 位平滑超车至第 1 位
    const swapP = easeOut((localT - 2.6) / 2.2);
    const items = [
      { name: '朵朵（化名）', spd: 81, y0: 610, y1: 745, isMe: false },
      { name: '一鸣（化名）', spd: 77, y0: 745, y1: 880, isMe: false },
      { name: '小宇（化名）', spd: speed, y0: 880, y1: 610, isMe: true },
      { name: '小满（化名）', spd: 72, y0: 1015, y1: 1015, isMe: false },
    ];
    items.forEach((it) => {
      const cy = it.y0 + (it.y1 - it.y0) * swapP;
      ctx.fillStyle = it.isMe ? '#E8F3FF' : '#FFFFFF';
      roundRect(ctx, 134, cy, 464, 108, 14);
      ctx.fill();
      if (it.isMe) {
        ctx.strokeStyle = '#2B7DE9';
        ctx.lineWidth = 2.5;
        roundRect(ctx, 134, cy, 464, 108, 14);
        ctx.stroke();
      }
      ctx.fillStyle = it.isMe ? '#1D7AFC' : '#1E2D40';
      ctx.font = '600 27px PromoSans, sans-serif';
      ctx.fillText(it.name, 166, cy + 64);
      ctx.fillStyle = it.isMe ? '#1EA896' : '#5E7288';
      ctx.fillText(`${it.spd} 字/分`, 430, cy + 64);
    });

    // 右侧：打字对照作答区
    ctx.fillStyle = '#FFFFFF';
    roundRect(ctx, 714, 148, 1630, 1146, 22);
    ctx.fill();

    ctx.fillStyle = '#18273B';
    ctx.font = '600 34px PromoSans, sans-serif';
    ctx.fillText('打字原文与实时输入对照', 776, 226);

    const typedLen = Math.min(fullSentence.length, Math.floor(clamp01((localT - 0.3) / 6.2) * fullSentence.length));
    const typedStr = fullSentence.slice(0, typedLen);
    const restStr = fullSentence.slice(typedLen);

    ctx.fillStyle = '#F7FAFD';
    roundRect(ctx, 776, 286, 1506, 260, 18);
    ctx.fill();
    ctx.font = '400 36px Consolas, monospace';
    ctx.fillStyle = '#1EA896';
    ctx.fillText(typedStr, 816, 424);
    const tw = ctx.measureText(typedStr).width;
    ctx.fillStyle = '#A0B0C4';
    ctx.fillText(restStr, 816 + tw, 424);

    // 速度成长实时小曲线
    ctx.fillStyle = '#18273B';
    ctx.font = '500 26px PromoSans, sans-serif';
    ctx.fillText('同题历史对比 · 本次实时速度曲线', 776, 640);

    ctx.strokeStyle = '#1D7AFC';
    ctx.lineWidth = 6;
    ctx.beginPath();
    const pts = 36;
    const drawN = Math.max(2, Math.floor(pts * clamp01(localT / 6.5)));
    for (let i = 0; i <= drawN; i++) {
      const px = 800 + i * 40;
      const py = 1040 - Math.pow(i / pts, 0.75) * 260 - Math.sin(i * 0.6) * 18;
      if (i === 0) ctx.moveTo(px, py);
      else ctx.lineTo(px, py);
    }
    ctx.stroke();

    ctx.fillStyle = '#7387A0';
    ctx.font = '400 22px PromoSans, sans-serif';
    ctx.fillText('上一次最高：62 字/分   →   本次实时：' + speed + ' 字/分', 776, 1180);

    tex.needsUpdate = true;
  }

  update(4.0);
  return { texture: tex, update };
}

/**
 * Shot 05 左屏：Python 交互终端动态敲码与规则判题变绿（4.3s 变绿）
 */
export function createPythonLiveUI({ anisotropy = 16 } = {}) {
  const { ctx, tex, W, H } = makeDynamicCanvas(anisotropy);
  const lines = [
    [['#7F8FA6', '1   '], ['#6A9955', '# 课堂任务：统计一周校园气象站有效日均温']],
    [['#7F8FA6', '2   '], ['#C586C0', 'def '], ['#DCDCAA', 'analyze_temps'], ['#D4D4D4', '(records):']],
    [['#7F8FA6', '3   '], ['#D4D4D4', '    valid = [t '], ['#C586C0', 'for '], ['#D4D4D4', 't '], ['#C586C0', 'in '], ['#D4D4D4', 'records '], ['#C586C0', 'if '], ['#B5CEA8', '0 <= t <= 45'], ['#D4D4D4', ']']],
    [['#7F8FA6', '4   '], ['#D4D4D4', '    avg = '], ['#DCDCAA', 'round'], ['#D4D4D4', '('], ['#DCDCAA', 'sum'], ['#D4D4D4', '(valid) / '], ['#DCDCAA', 'len'], ['#D4D4D4', '(valid), '], ['#B5CEA8', '1'], ['#D4D4D4', ')']],
    [['#7F8FA6', '5   '], ['#C586C0', '    return '], ['#D4D4D4', 'avg, '], ['#DCDCAA', 'max'], ['#D4D4D4', '(valid)']],
    [['#7F8FA6', '6   '], ['', '']],
    [['#7F8FA6', '7   '], ['#9CDCFE', 'data'], ['#D4D4D4', ' = ['], ['#B5CEA8', '18.5, 20.1, 19.8, 22.4, 21.0'], ['#D4D4D4', ']']],
    [['#7F8FA6', '8   '], ['#9CDCFE', 'mean_t, peak_t'], ['#D4D4D4', ' = '], ['#DCDCAA', 'analyze_temps'], ['#D4D4D4', '(data)']],
    [['#7F8FA6', '9   '], ['#DCDCAA', 'print'], ['#D4D4D4', '(f'], ['#CE9178', '"平均温度: {mean_t}℃ | 最高: {peak_t}℃"'], ['#D4D4D4', ')']],
  ];

  function update(localT) {
    ctx.fillStyle = '#0D131F';
    ctx.fillRect(0, 0, W, H);
    ctx.fillStyle = '#151E2E';
    ctx.fillRect(0, 0, W, 94);
    ['#FF5F56', '#FFBD2E', '#27C93F'].forEach((c, i) => {
      ctx.fillStyle = c;
      ctx.beginPath();
      ctx.arc(54 + i * 36, 47, 11, 0, Math.PI * 2);
      ctx.fill();
    });
    ctx.fillStyle = '#CBD6E6';
    ctx.font = '500 26px PromoSans, sans-serif';
    ctx.fillText('Python 交互终端 · 本机 Pyodide 沙箱 + 规则判题', 180, 56);

    const passP = easeOut((localT - 4.1) / 0.6);
    if (passP > 0.01) {
      ctx.save();
      ctx.globalAlpha = passP;
      ctx.fillStyle = 'rgba(48, 176, 143, 0.18)';
      roundRect(ctx, 1870, 22, 470, 50, 25);
      ctx.fill();
      ctx.strokeStyle = '#30B08F';
      ctx.lineWidth = 2;
      roundRect(ctx, 1870, 22, 470, 50, 25);
      ctx.stroke();
      ctx.fillStyle = '#5BE3BD';
      ctx.font = '600 23px PromoSans, sans-serif';
      ctx.fillText('✓ 规则判题通过 · 测试点 5 / 5', 1922, 55);
      ctx.restore();
    }

    // 逐行打字展开
    const totalChars = lines.reduce((acc, row) => acc + row.slice(1).reduce((s, [, t]) => s + t.length, 0), 0);
    let quota = Math.floor(clamp01((localT - 0.2) / 3.0) * totalChars);

    ctx.font = '400 34px Consolas, monospace';
    lines.forEach((segs, rowIdx) => {
      let x = 58;
      const y = 186 + rowIdx * 68;
      // 行号始终可见
      ctx.fillStyle = segs[0][0];
      ctx.fillText(segs[0][1], x, y);
      x += ctx.measureText(segs[0][1]).width;

      for (let s = 1; s < segs.length; s++) {
        const [col, txt] = segs[s];
        if (!txt || quota <= 0) continue;
        const take = txt.slice(0, quota);
        quota -= take.length;
        ctx.fillStyle = col;
        ctx.fillText(take, x, y);
        x += ctx.measureText(take).width;
      }
    });

    ctx.fillStyle = '#070B12';
    roundRect(ctx, 48, 820, W - 96, 480, 18);
    ctx.fill();
    ctx.strokeStyle = '#23324D';
    ctx.lineWidth = 2;
    roundRect(ctx, 48, 820, W - 96, 480, 18);
    ctx.stroke();

    ctx.fillStyle = '#7E95B8';
    ctx.font = '500 22px PromoSans, sans-serif';
    ctx.fillText('TERMINAL · 交互输入与输出回显', 88, 874);

    ctx.font = '400 32px Consolas, monospace';
    if (localT > 3.3) {
      ctx.fillStyle = '#409EFF';
      ctx.fillText('>>> run main.py', 88, 948);
    }
    if (localT > 3.8) {
      ctx.fillStyle = '#E8F0FA';
      ctx.fillText('平均温度: 20.4℃ | 最高: 22.4℃', 88, 1020);
    }
    if (localT > 4.2) {
      ctx.fillStyle = '#4CE0B3';
      ctx.fillText('✔ 5 组隐藏与公开测试点全部通过 · 用时 0.08s', 88, 1104);
    }
    ctx.fillStyle = '#8FA4C2';
    ctx.font = '400 24px PromoSans, sans-serif';
    ctx.fillText('演示数据 · 支持学生浏览器实时交互调试与正式提交规则判题', 88, 1236);
    tex.needsUpdate = true;
  }

  update(4.4);
  return { texture: tex, update };
}

/**
 * Shot 05 右屏：画程 LogicFlow 流程图能量光点流动 + 物联网波形滚动
 */
export function createFlowchartLiveUI({ anisotropy = 16 } = {}) {
  const { ctx, tex, W, H } = makeDynamicCanvas(anisotropy);

  function update(localT) {
    ctx.fillStyle = '#0F1726';
    ctx.fillRect(0, 0, W, H);

    ctx.fillStyle = 'rgba(130, 168, 220, 0.16)';
    for (let gx = 40; gx < W; gx += 48) {
      for (let gy = 110; gy < H; gy += 48) {
        ctx.beginPath();
        ctx.arc(gx, gy, 2, 0, Math.PI * 2);
        ctx.fill();
      }
    }

    ctx.fillStyle = '#162033';
    ctx.fillRect(0, 0, W, 94);
    ctx.fillStyle = '#DCE6F5';
    ctx.font = '500 27px PromoSans, sans-serif';
    ctx.fillText('画程 LogicFlow 流程图 · 结构验证与思维可视化', 56, 57);

    const drawEdge = (x1, y1, x2, y2, color = '#409EFF', label = '', pulse = 0) => {
      ctx.save();
      ctx.strokeStyle = color;
      ctx.lineWidth = 5;
      ctx.shadowColor = color;
      ctx.shadowBlur = 16;
      ctx.beginPath();
      const my = (y1 + y2) * 0.5;
      ctx.moveTo(x1, y1);
      ctx.bezierCurveTo(x1, my, x2, my, x2, y2);
      ctx.stroke();
      ctx.restore();

      // 沿贝塞尔曲线运动的能量光点
      const t = (pulse % 1 + 1) % 1;
      const it = 1 - t;
      const px = it * it * it * x1 + 3 * it * it * t * x1 + 3 * it * t * t * x2 + t * t * t * x2;
      const py = it * it * it * y1 + 3 * it * it * t * my + 3 * it * t * t * my + t * t * t * y2;
      ctx.fillStyle = '#FFFFFF';
      ctx.beginPath();
      ctx.arc(px, py, 6, 0, Math.PI * 2);
      ctx.fill();

      ctx.fillStyle = color;
      ctx.beginPath();
      ctx.moveTo(x2, y2);
      ctx.lineTo(x2 - 10, y2 - 16);
      ctx.lineTo(x2 + 10, y2 - 16);
      ctx.closePath();
      ctx.fill();

      if (label) {
        ctx.fillStyle = '#A8C4E8';
        ctx.font = '500 22px PromoSans, sans-serif';
        ctx.fillText(label, (x1 + x2) * 0.5 + 14, (y1 + y2) * 0.5 - 6);
      }
    };

    const pShift = localT * 0.65;
    drawEdge(860, 270, 860, 380, '#4CA8FF', '', pShift);
    drawEdge(860, 500, 860, 620, '#4CA8FF', '', pShift + 0.3);
    drawEdge(700, 720, 520, 870, '#38C8A4', '是', pShift + 0.6);
    drawEdge(1020, 720, 1200, 870, '#E6A23C', '否', pShift + 0.6);
    drawEdge(520, 990, 860, 1115, '#38C8A4', '', pShift + 0.9);
    drawEdge(1200, 990, 860, 1115, '#E6A23C', '', pShift + 0.9);

    const drawNode = (cx, cy, w, h, title, fill, stroke, shape = 'rect') => {
      ctx.save();
      ctx.shadowColor = 'rgba(0, 0, 0, 0.35)';
      ctx.shadowBlur = 24;
      ctx.fillStyle = fill;
      ctx.strokeStyle = stroke;
      ctx.lineWidth = 3;
      if (shape === 'diamond') {
        ctx.beginPath();
        ctx.moveTo(cx, cy - h * 0.65);
        ctx.lineTo(cx + w * 0.55, cy);
        ctx.lineTo(cx, cy + h * 0.65);
        ctx.lineTo(cx - w * 0.55, cy);
        ctx.closePath();
        ctx.fill();
        ctx.stroke();
      } else {
        roundRect(ctx, cx - w * 0.5, cy - h * 0.5, w, h, shape === 'pill' ? h * 0.5 : 16);
        ctx.fill();
        ctx.stroke();
      }
      ctx.restore();
      ctx.fillStyle = '#F5F9FF';
      ctx.font = '500 28px PromoSans, sans-serif';
      const tw = ctx.measureText(title).width;
      ctx.fillText(title, cx - tw * 0.5, cy + 10);
    };

    drawNode(860, 215, 290, 96, '开始', '#183654', '#409EFF', 'pill');
    drawNode(860, 440, 420, 108, '读取传感器光照值 L', '#1A2D46', '#56A8FF');
    drawNode(860, 710, 440, 150, 'L < 阈值 ？', '#20324D', '#62C8FF', 'diamond');
    drawNode(520, 930, 340, 106, '开启台灯照明', '#163D3B', '#30B08F');
    drawNode(1200, 930, 340, 106, '保持自然光模式', '#3B2F1D', '#E6A23C');
    drawNode(860, 1175, 290, 96, '结束', '#183654', '#409EFF', 'pill');

    ctx.save();
    ctx.shadowColor = 'rgba(0,0,0,0.45)';
    ctx.shadowBlur = 32;
    ctx.fillStyle = 'rgba(20, 31, 50, 0.92)';
    roundRect(ctx, 1660, 154, 680, 1120, 24);
    ctx.fill();
    ctx.restore();
    ctx.strokeStyle = 'rgba(100, 175, 255, 0.25)';
    ctx.lineWidth = 2;
    roundRect(ctx, 1660, 154, 680, 1120, 24);
    ctx.stroke();

    ctx.fillStyle = '#75B8FF';
    ctx.font = '500 22px PromoSans, sans-serif';
    ctx.fillText('嵌入式打字实时榜 · 演示数据', 1706, 214);
    ctx.fillStyle = '#FFFFFF';
    ctx.font = '600 32px PromoSans, sans-serif';
    ctx.fillText('课堂同题历史对比', 1706, 264);

    const ranks = [
      ['1', '小宇（化名）', '86 字/分', '+12 ↑', '#30B08F'],
      ['2', '朵朵（化名）', '81 字/分', '+8 ↑', '#409EFF'],
      ['3', '一鸣（化名）', '77 字/分', '+5 ↑', '#409EFF'],
      ['4', '小满（化名）', '74 字/分', '基准', '#D4A14B'],
    ];
    ranks.forEach(([no, name, speed, delta, col], idx) => {
      const ry = 316 + idx * 124;
      ctx.fillStyle = idx === 0 ? 'rgba(48, 176, 143, 0.14)' : 'rgba(255, 255, 255, 0.04)';
      roundRect(ctx, 1706, ry, 588, 102, 16);
      ctx.fill();
      ctx.fillStyle = col;
      ctx.font = '600 28px PromoSans, sans-serif';
      ctx.fillText(no, 1736, ry + 62);
      ctx.fillStyle = '#EAF1FA';
      ctx.fillText(name, 1796, ry + 62);
      ctx.fillStyle = '#B8CBE0';
      ctx.fillText(speed, 2020, ry + 62);
      ctx.fillStyle = col;
      ctx.fillText(delta, 2180, ry + 62);
    });

    ctx.fillStyle = '#75B8FF';
    ctx.font = '500 22px PromoSans, sans-serif';
    ctx.fillText('物联网实验 · 掌控板 MQTT 实时传感', 1706, 862);

    ctx.strokeStyle = '#38D6B0';
    ctx.lineWidth = 4;
    ctx.beginPath();
    for (let i = 0; i <= 40; i++) {
      const px = 1710 + i * 14.2;
      const py = 1040 - Math.sin(i * 0.34 + localT * 2.2) * 58 - Math.cos(i * 0.72 - localT * 1.4) * 28;
      if (i === 0) ctx.moveTo(px, py);
      else ctx.lineTo(px, py);
    }
    ctx.stroke();

    ctx.fillStyle = '#8AA0BC';
    ctx.font = '400 20px PromoSans, sans-serif';
    ctx.fillText('全化名演示数据 · 实时榜嵌于统计栏不遮挡作答区', 1706, 1228);
    tex.needsUpdate = true;
  }

  update(4.4);
  return { texture: tex, update };
}

/**
 * Shot 06：教师精准批改与 AI 辅助建议确认边界（3.8s 教师点击采用确认）
 */
export function createGradingLiveUI({ anisotropy = 16 } = {}) {
  const { ctx, tex, W, H } = makeDynamicCanvas(anisotropy);

  function update(localT) {
    ctx.fillStyle = '#F7F5F0';
    ctx.fillRect(0, 0, W, H);

    ctx.fillStyle = '#FFFFFF';
    ctx.fillRect(0, 0, W, 94);
    ctx.fillStyle = '#1D2B3D';
    ctx.font = '500 28px PromoSans, sans-serif';
    ctx.fillText('教师批改工作台 · 多格式高清预览', 56, 58);

    ctx.fillStyle = '#EEF3FA';
    roundRect(ctx, 1860, 22, 480, 50, 25);
    ctx.fill();
    ctx.fillStyle = '#3B5878';
    ctx.font = '400 22px PromoSans, sans-serif';
    ctx.fillText('演示作品：小宇（化名）· 操作题', 1916, 55);

    // 左侧：学生高清作品预览区（模拟精美的智能家居信息科技设计方案）
    ctx.save();
    ctx.shadowColor = 'rgba(20, 34, 58, 0.08)';
    ctx.shadowBlur = 32;
    ctx.fillStyle = '#FFFFFF';
    roundRect(ctx, 56, 134, 1380, 1160, 22);
    ctx.fill();
    ctx.restore();

    ctx.fillStyle = '#2B7DE9';
    ctx.font = '600 38px PromoSerif, sans-serif';
    ctx.fillText('校园智慧节电系统设计方案', 120, 226);
    ctx.fillStyle = '#6A7B90';
    ctx.font = '400 23px PromoSans, sans-serif';
    ctx.fillText('原格式高清转换预览 · LibreOffice / 网页沙箱无损呈现', 120, 274);

    // 作品示意图框
    ctx.fillStyle = '#F6F9FD';
    roundRect(ctx, 120, 326, 1250, 540, 18);
    ctx.fill();
    const nodes = [
      ['光线传感器采集', 220, 540, '#2B7DE9'],
      ['阈值判断 (<300lx)', 580, 540, '#D49A3A'],
      ['控制继电器调光', 940, 540, '#1EA896'],
    ];
    nodes.forEach(([t, nx, ny, c], i) => {
      ctx.fillStyle = '#FFFFFF';
      roundRect(ctx, nx, ny, 290, 120, 16);
      ctx.fill();
      ctx.strokeStyle = c;
      ctx.lineWidth = 3;
      roundRect(ctx, nx, ny, 290, 120, 16);
      ctx.stroke();
      ctx.fillStyle = '#1A293B';
      ctx.font = '500 24px PromoSans, sans-serif';
      ctx.fillText(t, nx + 34, ny + 68);
      if (i < 2) {
        ctx.strokeStyle = '#9BB2CC';
        ctx.lineWidth = 4;
        ctx.beginPath();
        ctx.moveTo(nx + 296, ny + 60);
        ctx.lineTo(nx + 354, ny + 60);
        ctx.stroke();
      }
    });

    ctx.fillStyle = '#4B5D73';
    ctx.font = '400 26px PromoSans, sans-serif';
    ctx.fillText('设计说明：通过环境光照阈值触发节能开关，并记录每日节电统计数据。', 120, 966);
    ctx.fillText('结构完整、逻辑闭环清晰，具备实际可测性。', 120, 1022);

    // 右侧：AI 建议 + 教师采用确认栏
    ctx.save();
    ctx.shadowColor = 'rgba(20, 34, 58, 0.10)';
    ctx.shadowBlur = 32;
    ctx.fillStyle = '#FFFFFF';
    roundRect(ctx, 1480, 134, 864, 1160, 22);
    ctx.fill();
    ctx.restore();

    const aiP = easeOut((localT - 0.7) / 1.0);
    ctx.save();
    ctx.globalAlpha = aiP;
    ctx.fillStyle = '#F2F7FF';
    roundRect(ctx, 1532, 188, 760, 420, 18);
    ctx.fill();
    ctx.strokeStyle = '#B8D4FA';
    ctx.lineWidth = 2;
    roundRect(ctx, 1532, 188, 760, 420, 18);
    ctx.stroke();

    ctx.fillStyle = '#1D7AFC';
    ctx.font = '600 26px PromoSans, sans-serif';
    ctx.fillText('✦ AI 批改建议（仅供参考，须教师确认）', 1574, 250);
    ctx.fillStyle = '#1B2A3C';
    ctx.font = '600 44px PromoSans, sans-serif';
    ctx.fillText('建议分：96 分', 1574, 330);
    ctx.fillStyle = '#4E6178';
    ctx.font = '400 24px PromoSans, sans-serif';
    ctx.fillText('优点：传感器采集与阈值分支清晰合理。', 1574, 412);
    ctx.fillText('建议：可补充异常数据过滤边界条件。', 1574, 464);
    ctx.restore();

    const confirmed = localT >= 3.8;
    // 「采用并确认」按钮
    const btnX = 1532, btnY = 672, btnW = 760, btnH = 88;
    ctx.fillStyle = confirmed ? '#1EA896' : '#1D7AFC';
    roundRect(ctx, btnX, btnY, btnW, btnH, 16);
    ctx.fill();
    ctx.fillStyle = '#FFFFFF';
    ctx.font = '600 28px PromoSans, sans-serif';
    ctx.fillText(confirmed ? '✓ 教师已采用并确认正式成绩：96 分' : '采用建议并确认正式成绩', 1660, 727);

    // 教师温暖评语框（确认后柔和浮现）
    const confP = easeOut((localT - 3.8) / 0.8);
    if (confP > 0.01) {
      ctx.save();
      ctx.globalAlpha = confP;
      ctx.fillStyle = '#F2FBF8';
      roundRect(ctx, 1532, 810, 760, 380, 18);
      ctx.fill();
      ctx.strokeStyle = '#9CE0CF';
      ctx.lineWidth = 2;
      roundRect(ctx, 1532, 810, 760, 380, 18);
      ctx.stroke();
      ctx.fillStyle = '#146E62';
      ctx.font = '600 28px PromoSans, sans-serif';
      ctx.fillText('教师评语已同步至学生端', 1574, 882);
      ctx.fillStyle = '#2B4257';
      ctx.font = '400 25px PromoSans, sans-serif';
      ctx.fillText('“方案设计贴近生活，思考很扎实！下节课', 1574, 962);
      ctx.fillText('可以试着用掌控板实测你的阈值方案。”', 1574, 1014);
      ctx.restore();
    }

    // 模拟精致白色光标平滑移动到按钮并点击
    if (localT > 2.2 && localT < 4.8) {
      const mp = easeOut((localT - 2.2) / 1.4);
      const cx = 2180 - mp * 280;
      const cy = 960 - mp * 240;
      if (localT >= 3.7 && localT <= 4.3) {
        const rp = (localT - 3.7) / 0.6;
        ctx.strokeStyle = `rgba(255,255,255,${1 - rp})`;
        ctx.lineWidth = 4;
        ctx.beginPath();
        ctx.arc(cx, cy, 12 + rp * 48, 0, Math.PI * 2);
        ctx.stroke();
      }
      ctx.fillStyle = '#FFFFFF';
      ctx.strokeStyle = '#182638';
      ctx.lineWidth = 3;
      ctx.beginPath();
      ctx.moveTo(cx, cy);
      ctx.lineTo(cx, cy + 34);
      ctx.lineTo(cx + 10, cy + 24);
      ctx.lineTo(cx + 24, cy + 24);
      ctx.closePath();
      ctx.fill();
      ctx.stroke();
    }

    tex.needsUpdate = true;
  }

  update(4.5);
  return { texture: tex, update };
}

/**
 * Shot 07：班级百分制均分对比 + 个人成长轨迹卡片（全化名演示数据）
 */
export function createAnalyticsLiveUI({ anisotropy = 16 } = {}) {
  const { ctx, tex, W, H } = makeDynamicCanvas(anisotropy);

  function update(localT) {
    ctx.fillStyle = '#0D1727';
    ctx.fillRect(0, 0, W, H);

    ctx.fillStyle = '#152238';
    ctx.fillRect(0, 0, W, 94);
    ctx.fillStyle = '#E4EEFA';
    ctx.font = '500 28px PromoSans, sans-serif';
    ctx.fillText('多维学情分析 · 班级百分制对比与个体成长', 56, 58);
    ctx.fillStyle = '#F0C066';
    ctx.font = '400 22px PromoSans, sans-serif';
    ctx.fillText('演示数据（非真实学生成绩）', 2000, 56);

    // 左侧：班级对比柱状图平滑生长
    ctx.fillStyle = 'rgba(22, 36, 58, 0.9)';
    roundRect(ctx, 56, 138, 1280, 1156, 22);
    ctx.fill();
    ctx.fillStyle = '#DCE8F7';
    ctx.font = '600 32px PromoSans, sans-serif';
    ctx.fillText('年级各班实践均分对比（百分制）', 106, 212);

    const bars = [
      ['1 班', 86, '#409EFF'],
      ['2 班', 89, '#409EFF'],
      ['3 班', 84, '#409EFF'],
      ['4 班', 92, '#30B08F'],
      ['5 班', 88, '#409EFF'],
      ['6 班', 91, '#E6A23C'],
    ];
    const barGrow = easeOut((localT - 0.4) / 2.0);
    bars.forEach(([cls, val, col], idx) => {
      const bx = 140 + idx * 190;
      const bh = (val / 100) * 680 * barGrow;
      const by = 1040 - bh;
      ctx.fillStyle = col;
      roundRect(ctx, bx, by, 108, Math.max(8, bh), 14);
      ctx.fill();
      ctx.fillStyle = '#FFFFFF';
      ctx.font = '600 28px PromoSans, sans-serif';
      ctx.fillText(`${Math.round(val * barGrow)}`, bx + 32, by - 18);
      ctx.fillStyle = '#9BB2CC';
      ctx.font = '400 24px PromoSans, sans-serif';
      ctx.fillText(cls, bx + 26, 1094);
    });

    // 右侧：个体成长金色曲线卡片
    ctx.fillStyle = 'rgba(24, 39, 64, 0.94)';
    roundRect(ctx, 1378, 138, 966, 1156, 22);
    ctx.fill();
    ctx.strokeStyle = 'rgba(230, 180, 90, 0.35)';
    ctx.lineWidth = 2.5;
    roundRect(ctx, 1378, 138, 966, 1156, 22);
    ctx.stroke();

    ctx.fillStyle = '#F0C066';
    ctx.font = '500 24px PromoSans, sans-serif';
    ctx.fillText('个人成长轨迹 · 演示档案', 1434, 212);
    ctx.fillStyle = '#FFFFFF';
    ctx.font = '600 42px PromoSans, sans-serif';
    ctx.fillText('小宇（化名）', 1434, 280);
    ctx.fillStyle = '#9BB2CC';
    ctx.font = '400 25px PromoSans, sans-serif';
    ctx.fillText('打字速度 62 → 86 字/分 · Python 连续 4 课满分', 1434, 336);

    const lineP = clamp01((localT - 1.2) / 2.8);
    ctx.strokeStyle = '#F5C469';
    ctx.lineWidth = 6;
    ctx.beginPath();
    const nPts = 28;
    const maxI = Math.max(2, Math.floor(nPts * lineP));
    for (let i = 0; i <= maxI; i++) {
      const px = 1450 + i * 30;
      const py = 960 - Math.pow(i / nPts, 0.85) * 420 - Math.sin(i * 0.5) * 20;
      if (i === 0) ctx.moveTo(px, py);
      else ctx.lineTo(px, py);
    }
    ctx.stroke();

    ctx.fillStyle = '#73E0BE';
    ctx.font = '500 28px PromoSans, sans-serif';
    ctx.fillText('“每一次微小进步，都被认真记录。”', 1434, 1164);

    tex.needsUpdate = true;
  }

  update(4.0);
  return { texture: tex, update };
}
