import * as THREE from 'three';
import { createMirrorFloor } from '../core/mirrorFloor.js';
import { createSunbeamMesh, createBokehDust } from '../core/volumetrics.js';
import { showMinimalCaption, clamp01, easeOutCubic, easeInOutCubic } from '../core/hudAnimator.js';

export function buildAct04({ researchTextures, researchTopics, maxAnisotropy }) {
  const root = new THREE.Group();
  root.add(createMirrorFloor({ width: 120, depth: 120, y: -1.85, texSize: 1024, tintOpacity: 0.62 }));

  root.add(new THREE.AmbientLight(0xdce8f8, 0.85));
  const rim = new THREE.DirectionalLight(0xffcf88, 1.8);
  rim.position.set(0, 14, -12);
  root.add(rim);

  // 95 张真实教研照片，飞入并汇聚成 168° 弧形 5 层数字影像巨墙
  const total = 95;
  const cols = 19; // 19 列 x 5 行 = 95 张，横幅更宏伟，镜面地板对称倒映更清晰
  const rows = 5;
  const radius = 18.2;
  const arcSpan = Math.PI * 0.94;

  const cardGeo = new THREE.PlaneGeometry(1.66, 1.11);
  const edgeGeo = new THREE.EdgesGeometry(new THREE.BoxGeometry(1.69, 1.14, 0.02));
  const edgeMat = new THREE.LineBasicMaterial({ color: 0xaad4ff, transparent: true, opacity: 0.46 });

  let seed = 404;
  const rand = () => { seed = (seed * 1664525 + 1013904223) >>> 0; return s_norm(seed); };
  function s_norm(s) { return s / 4294967296; }

  const cards = [];
  for (let i = 0; i < total; i++) {
    const tex = researchTextures[i % Math.max(1, researchTextures.length)];
    if (tex) {
      tex.colorSpace = THREE.SRGBColorSpace;
      tex.anisotropy = maxAnisotropy;
    }
    const g = new THREE.Group();
    const mat = new THREE.MeshBasicMaterial({ map: tex || null, toneMapped: false, side: THREE.DoubleSide });
    g.add(new THREE.Mesh(cardGeo, mat));
    g.add(new THREE.LineSegments(edgeGeo, edgeMat));
    root.add(g);

    const r = Math.floor(i / cols);
    const c = i % cols;
    const theta = -arcSpan * 0.5 + (c / (cols - 1)) * arcSpan;
    const tx = Math.sin(theta) * radius;
    const tz = -Math.cos(theta) * radius + 2.0;
    const ty = -0.35 + r * 1.42;

    // 起始飞入位置（从镜头四周、上方与后方不同方向飞入）
    const sx = (rand() - 0.5) * 36.0;
    const sy = 0.5 + rand() * 14.0;
    const sz = 16.0 - rand() * 38.0;
    const srx = (rand() - 0.5) * 0.8;
    const sry = (rand() - 0.5) * 1.8;

    cards.push({
      g,
      startPos: new THREE.Vector3(sx, sy, sz),
      endPos: new THREE.Vector3(tx, ty, tz),
      startRot: new THREE.Euler(srx, sry, (rand() - 0.5) * 0.35),
      endRot: new THREE.Euler(0, -theta, 0),
      delay: (i % 16) * 0.14 + Math.floor(i / 16) * 0.18,
    });
  }

  // 顶部倾泻而下的丁达尔金色光柱
  const beams = [];
  for (let i = 0; i < 5; i++) {
    const b = createSunbeamMesh({ width: 5.5, height: 15.0, color: 0xffd58a, opacity: 0.16 });
    b.position.set(-10 + i * 5.0, 5.2, -10 - Math.abs(i - 2) * 2.5);
    b.rotation.z = (i - 2) * -0.15;
    root.add(b);
    beams.push(b);
  }

  const dust = createBokehDust({
    count: 260,
    bounds: [36, 12, 32],
    colorA: 0xffd480,
    colorB: 0x70c6ff,
    size: 0.18,
    opacity: 0.48,
    seed: 4004,
  });
  dust.position.set(0, 2.5, -6);
  root.add(dust);

  const topThemes = [
    researchTopics?.[0]?.title || '学为中心 · 小学信息科技课堂教学研修',
    researchTopics?.[3]?.title || '县初中信息科技骨干带徒与新教材研修',
    researchTopics?.[7]?.title || '县中小学信息科技教师 AI 基本功比赛',
  ];

  return {
    root,
    duration: 24.6,
    grade: { vignette: 0.34, warmth: 0.04, grain: 0.014, bloomStrength: 0.25, exposure: 1.04 },
    update(localT, camera) {
      // 0-12s 照片飞入并在空中悬浮穿梭；12-16.5s 丝滑吸附汇聚至 180° 弧形巨墙
      cards.forEach((c, idx) => {
        const flyP = easeInOutCubic((localT - c.delay * 0.5) / 8.5);
        const lockP = easeInOutCubic((localT - 9.8 - (idx % 12) * 0.15) / 3.8);
        const midPos = new THREE.Vector3().lerpVectors(
          c.startPos,
          new THREE.Vector3(c.endPos.x * 0.65, c.endPos.y * 0.85 + 0.5, c.endPos.z * 0.55 + 4.0),
          flyP
        );
        c.g.position.lerpVectors(midPos, c.endPos, lockP);

        c.g.rotation.x = c.startRot.x * (1 - lockP);
        c.g.rotation.y = c.startRot.y * (1 - lockP) + c.endRot.y * lockP;
        c.g.rotation.z = c.startRot.z * (1 - lockP);
      });

      beams.forEach((b, i) => { b.material.uniforms.uTime.value = localT + i; });
      dust.material.uniforms.uTime.value = localT;

      if (localT < 8.0) {
        // 镜头向前穿梭于飞舞的教研照片之间
        const p = easeInOutCubic(localT / 8.0);
        camera.position.set(Math.sin(p * 3.0) * 1.4, 1.4 + p * 0.6, 12.0 - p * 12.5);
        camera.lookAt(0, 2.2, -10.0);
      } else if (localT < 14.0) {
        // 镜头放缓，近距离横向凝视代表性教研实拍照片
        const p = easeInOutCubic((localT - 8.0) / 6.0);
        camera.position.set(-4.5 + p * 8.5, 2.3 + Math.sin(p * Math.PI) * 0.4, -0.5 - p * 3.0);
        camera.lookAt(-1.5 + p * 3.0, 2.5, -14.5);
      } else {
        // 史诗级后拉与低角仰拍圆弧环绕，将整座 96 图 165° 巨墙尽收眼底！
        const p = easeInOutCubic((localT - 14.0) / 10.6);
        const angle = -0.22 + p * 0.44;
        const dist = 4.0 + p * 14.5;
        camera.position.set(Math.sin(angle) * dist, 1.6 + p * 1.8, -1.5 + Math.cos(angle) * dist);
        camera.lookAt(0, 2.8, -13.5);
      }
    },
    renderHUD(hud, localT) {
      if (localT >= 8.2 && localT <= 13.8) {
        const idx = localT < 10.1 ? 0 : localT < 12.0 ? 1 : 2;
        const alpha = Math.min(easeOutCubic((localT - 8.2) / 0.6), clamp01((13.8 - localT) / 0.6));
        hud.innerHTML = `
          <div class="research-callout" style="opacity:${alpha.toFixed(4)}">
            <div class="rc-tag">真实教研活动现场 · 111 条教研实录</div>
            <div class="rc-title">${topThemes[idx]}</div>
          </div>
          <div class="minimal-caption" style="opacity:${alpha.toFixed(4)}">
            <div class="line-main">无数真实的课堂瞬间，在交流与共研中彼此照亮</div>
          </div>
        `;
      } else if (localT >= 1.0 && localT <= 6.8) {
        showMinimalCaption(hud, localT, 1.0, 6.8, '百场教研，万次同行');
      } else if (localT >= 15.8 && localT <= 23.2) {
        showMinimalCaption(hud, localT, 15.8, 23.2, '从一间教室，到六十六所学校的同频共振', '66 所活跃学校 · 1,479 节真实课堂 · 327 份精品课例');
      } else {
        hud.innerHTML = '';
      }
    },
  };
}
