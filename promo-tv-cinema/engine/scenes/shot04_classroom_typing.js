import * as THREE from 'three';
import { createGlassDisplay, createFloatingGlassCard } from '../core/deviceRig.js';
import { createBokehDust } from '../core/volumetrics.js';
import { animateHUD, easeOutCubic } from '../core/hudAnimator.js';

function makeTaskPillTexture(label, sub, col, anisotropy = 16) {
  const c = document.createElement('canvas');
  c.width = 640;
  c.height = 320;
  const ctx = c.getContext('2d');
  ctx.fillStyle = 'rgba(255,255,255,0.95)';
  ctx.beginPath();
  ctx.roundRect(16, 16, 608, 288, 36);
  ctx.fill();
  ctx.strokeStyle = col;
  ctx.lineWidth = 4;
  ctx.stroke();

  ctx.fillStyle = col;
  ctx.beginPath();
  ctx.arc(82, 118, 22, 0, Math.PI * 2);
  ctx.fill();

  ctx.fillStyle = '#162436';
  ctx.font = '600 50px PromoSans, "Microsoft YaHei", sans-serif';
  ctx.fillText(label, 128, 134);
  ctx.fillStyle = '#586B82';
  ctx.font = '400 30px PromoSans, "Microsoft YaHei", sans-serif';
  ctx.fillText(sub, 64, 222);

  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.anisotropy = anisotropy;
  return tex;
}

export function buildShot04({ plateTexture, classroomUI, maxAnisotropy }) {
  const root = new THREE.Group();
  plateTexture.colorSpace = THREE.SRGBColorSpace;
  plateTexture.anisotropy = maxAnisotropy;

  const bgMat = new THREE.MeshBasicMaterial({ map: plateTexture, toneMapped: false });
  const bgMesh = new THREE.Mesh(new THREE.PlaneGeometry(15.2, 8.55), bgMat);
  bgMesh.position.set(0, 0, -3.5);
  root.add(bgMesh);

  const key = new THREE.DirectionalLight(0xfff4e2, 2.2);
  key.position.set(-4, 5, 6);
  root.add(key);
  root.add(new THREE.AmbientLight(0xffffff, 0.85));

  const mainScreen = createGlassDisplay({
    width: 4.15,
    height: 2.34,
    metalColor: 0xd4dce6,
    screenTexture: classroomUI.texture,
    emissiveIntensity: 0.96,
  });
  mainScreen.group.position.set(0.32, 0.24, 0.15);
  mainScreen.group.rotation.set(0.02, -0.15, 0);
  root.add(mainScreen.group);

  // 左侧悬浮两张轻量任务徽章卡
  const c1 = createFloatingGlassCard({
    width: 1.38,
    height: 0.69,
    texture: makeTaskPillTexture('四维测评', '选择 · 判断 · 操作 · 打字', '#1D7AFC', maxAnisotropy),
  });
  c1.position.set(-2.32, 0.72, 1.0);
  c1.rotation.set(0.02, 0.22, 0);
  root.add(c1);

  const c2 = createFloatingGlassCard({
    width: 1.38,
    height: 0.69,
    texture: makeTaskPillTexture('打字实时榜', '嵌于统计栏 · 同题对比', '#1EA896', maxAnisotropy),
  });
  c2.position.set(-2.22, -0.22, 1.2);
  c2.rotation.set(-0.02, 0.24, 0);
  root.add(c2);

  const dust = createBokehDust({
    count: 55,
    bounds: [10, 5, 3],
    colorA: 0xffe4b8,
    colorB: 0x9fd8ff,
    size: 0.14,
    opacity: 0.38,
    seed: 202604,
  });
  dust.position.set(0, 0, 1.3);
  root.add(dust);

  return {
    root,
    duration: 8.5,
    grade: { vignette: 0.18, warmth: 0.03, grain: 0.011, bloomStrength: 0.15, exposure: 1.01 },
    update(localT, camera) {
      classroomUI.update(localT);
      const p = Math.min(1, Math.max(0, localT / 8.0));
      camera.position.set(-0.22 + p * 0.36, 0.04, 7.65 - p * 0.45);
      camera.lookAt(0.0, 0.06, 0.2);

      const p1 = easeOutCubic((localT - 0.3) / 1.0);
      const p2 = easeOutCubic((localT - 0.7) / 1.0);
      c1.position.y = 0.72 - (1 - p1) * 0.35 + Math.sin(localT * 1.1) * 0.025;
      c2.position.y = -0.22 - (1 - p2) * 0.35 + Math.sin(localT * 1.0 + 1.2) * 0.025;
      mainScreen.group.position.y = 0.24 + Math.sin(localT * 0.9) * 0.02;
      dust.material.uniforms.uTime.value = localT;
    },
    renderHUD(hud, localT) {
      hud.className = 'theme-light';
      hud.innerHTML = `
        <div class="eyebrow">选择 · 判断 · 操作 · 打字实时榜</div>
        <div class="demo-badge">全化名演示数据 · 嵌入统计栏不遮挡题目</div>
        <div class="hero-caption-box right">
          <div class="hero-title">让练习，走进真实的任务</div>
          <div class="hero-sub">实时反馈 · 同题历史速度对比</div>
        </div>
      `;
      animateHUD(hud, localT, 8.5);
    },
  };
}
