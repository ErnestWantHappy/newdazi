import * as THREE from 'three';
import { createFloatingGlassCard } from '../core/deviceRig.js';
import { createBokehDust } from '../core/volumetrics.js';
import { animateHUD, easeOutCubic } from '../core/hudAnimator.js';

function makeRealUiGlassTexture(img, title, tag, anisotropy = 16) {
  const c = document.createElement('canvas');
  c.width = 960;
  c.height = 600;
  const ctx = c.getContext('2d');
  ctx.fillStyle = 'rgba(16, 26, 44, 0.94)';
  ctx.beginPath();
  ctx.roundRect(10, 10, 940, 580, 26);
  ctx.fill();
  ctx.strokeStyle = 'rgba(110, 185, 255, 0.42)';
  ctx.lineWidth = 3;
  ctx.stroke();

  if (img) {
    ctx.save();
    ctx.beginPath();
    ctx.roundRect(26, 84, 908, 488, 16);
    ctx.clip();
    ctx.drawImage(img, 26, 84, 908, 488);
    ctx.restore();
  }
  ctx.fillStyle = '#5BB8FF';
  ctx.font = '500 24px PromoSans, sans-serif';
  ctx.fillText(tag, 34, 56);
  ctx.fillStyle = '#FFFFFF';
  ctx.font = '600 28px PromoSans, sans-serif';
  ctx.fillText(title, 260, 56);

  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.anisotropy = anisotropy;
  return tex;
}

export function buildShot08({ plateTexture, uiOverviewImg, uiExamImg, uiResearchImg, maxAnisotropy }) {
  const root = new THREE.Group();
  plateTexture.colorSpace = THREE.SRGBColorSpace;
  plateTexture.anisotropy = maxAnisotropy;

  const bgMat = new THREE.MeshBasicMaterial({ map: plateTexture, toneMapped: false });
  const bgMesh = new THREE.Mesh(new THREE.PlaneGeometry(16.0, 9.0), bgMat);
  bgMesh.position.set(0, 0, -3.8);
  root.add(bgMesh);

  // 3D 海岸线校点光网络（66 枚校点星光 + 弧线连线，略微上收给底部字幕留出纯净海面）
  const netGroup = new THREE.Group();
  netGroup.position.set(0, 0.08, 0.2);
  netGroup.scale.set(0.88, 0.72, 0.88);
  netGroup.rotation.x = -0.34;
  root.add(netGroup);

  const pts = [];
  let s = 808;
  const rand = () => { s = (s * 1664525 + 1013904223) >>> 0; return s / 4294967296; };

  const nodeGeo = new THREE.SphereGeometry(0.042, 10, 10);
  const nodes = [];
  for (let i = 0; i < 66; i++) {
    const x = (rand() - 0.5) * 8.2;
    const y = (rand() - 0.5) * 3.0;
    const z = (rand() - 0.5) * 0.6;
    const v = new THREE.Vector3(x, y, z);
    pts.push(v);
    const mat = new THREE.MeshBasicMaterial({
      color: i % 3 === 0 ? 0xffd074 : 0x5cc4ff,
      transparent: true,
      opacity: 0.9,
    });
    const m = new THREE.Mesh(nodeGeo, mat);
    m.position.copy(v);
    netGroup.add(m);
    nodes.push(m);
  }

  // 优雅弧线连接部分节点
  for (let i = 0; i < 28; i++) {
    const a = pts[i];
    const b = pts[(i * 7 + 3) % pts.length];
    const mid = a.clone().add(b).multiplyScalar(0.5);
    mid.z += 0.45 + rand() * 0.4;
    const curve = new THREE.QuadraticBezierCurve3(a, mid, b);
    const lineGeo = new THREE.BufferGeometry().setFromPoints(curve.getPoints(24));
    const lineMat = new THREE.LineBasicMaterial({
      color: i % 2 === 0 ? 0xffcf78 : 0x56c0ff,
      transparent: true,
      opacity: 0.36,
    });
    netGroup.add(new THREE.Line(lineGeo, lineMat));
  }

  // 远景轻盈悬浮 3 张脱敏真实界面玻璃卡
  const cardData = [
    { img: uiOverviewImg, title: '平台概览', tag: '全县互联', x: -2.2, y: 0.92, z: 0.85, ry: 0.16 },
    { img: uiExamImg, title: '区域抽测', tag: '科学评测', x: 0.0, y: 1.08, z: 0.60, ry: 0.0 },
    { img: uiResearchImg, title: '教研协同', tag: '共享共研', x: 2.2, y: 0.92, z: 0.85, ry: -0.16 },
  ];
  const cards = cardData.map((d) => {
    const card = createFloatingGlassCard({
      width: 1.72,
      height: 1.07,
      texture: makeRealUiGlassTexture(d.img, d.title, d.tag, maxAnisotropy),
    });
    card.position.set(d.x, d.y, d.z);
    card.rotation.set(0.04, d.ry, 0);
    root.add(card);
    return { card, baseY: d.y };
  });

  const dust = createBokehDust({
    count: 90,
    bounds: [11, 5, 4],
    colorA: 0xffd07a,
    colorB: 0x6ac8ff,
    size: 0.15,
    opacity: 0.5,
    seed: 202608,
  });
  dust.position.set(0, 0, 1.0);
  root.add(dust);

  return {
    root,
    duration: 5.5,
    grade: { vignette: 0.30, warmth: 0.045, grain: 0.013, bloomStrength: 0.25, exposure: 1.04 },
    update(localT, camera) {
      const p = easeOutCubic(localT / 5.2);
      camera.position.set(0, 0.22 - p * 0.12, 7.6 - p * 0.55);
      camera.lookAt(0, 0.15, 0);

      nodes.forEach((n, idx) => {
        const appear = easeOutCubic((localT - (idx / 66) * 2.2) / 0.5);
        n.scale.setScalar(0.01 + appear * 0.99);
      });
      cards.forEach((c, idx) => {
        const cp = easeOutCubic((localT - (0.4 + idx * 0.25)) / 1.1);
        c.card.position.y = c.baseY - (1 - cp) * 0.32 + Math.sin(localT * 1.0 + idx) * 0.025;
      });
      dust.material.uniforms.uTime.value = localT;
    },
    renderHUD(hud, localT) {
      hud.className = '';
      hud.innerHTML = `
        <div class="eyebrow">区域抽测 · 教研协同 · 共建共享</div>
        <div class="hero-caption-box center">
          <div class="hero-title">从一间教室，到一座城</div>
          <div class="hero-sub">微光汇聚 · 每一份经验共同生长</div>
        </div>
      `;
      animateHUD(hud, localT, 5.5);
    },
  };
}
