import * as THREE from 'three';
import { createGlassDisplay, createFloatingGlassCard } from '../core/deviceRig.js';
import { createBokehDust } from '../core/volumetrics.js';
import { animateHUD } from '../core/hudAnimator.js';

function makeBadgeCardTexture(title, sub, accentColor, anisotropy = 16) {
  const c = document.createElement('canvas');
  c.width = 960;
  c.height = 540;
  const ctx = c.getContext('2d');

  // 磨砂玻璃质感卡片
  ctx.fillStyle = 'rgba(255, 255, 255, 0.94)';
  ctx.beginPath();
  ctx.roundRect(20, 20, 920, 500, 44);
  ctx.fill();

  ctx.strokeStyle = 'rgba(28, 78, 138, 0.16)';
  ctx.lineWidth = 4;
  ctx.stroke();

  // 左侧强调竖条
  ctx.fillStyle = accentColor;
  ctx.beginPath();
  ctx.roundRect(66, 92, 16, 356, 8);
  ctx.fill();

  ctx.fillStyle = '#18283C';
  ctx.font = '600 66px PromoSans, "Microsoft YaHei", sans-serif';
  ctx.fillText(title, 124, 210);

  ctx.fillStyle = '#4B617A';
  ctx.font = '400 38px PromoSans, "Microsoft YaHei", sans-serif';
  ctx.fillText(sub, 124, 305);

  ctx.fillStyle = accentColor;
  ctx.font = '500 30px PromoSans, "Microsoft YaHei", sans-serif';
  ctx.fillText('● 已同步课程资源库与教师工作台', 124, 412);

  const tex = new THREE.CanvasTexture(c);
  tex.colorSpace = THREE.SRGBColorSpace;
  tex.anisotropy = anisotropy;
  return tex;
}

export function buildShot03({ plateTexture, textbookUI, maxAnisotropy }) {
  const root = new THREE.Group();
  plateTexture.colorSpace = THREE.SRGBColorSpace;
  plateTexture.anisotropy = maxAnisotropy;

  // 背景奶油工作室虚化底板
  const bgGeo = new THREE.PlaneGeometry(15.2, 8.55);
  const bgMat = new THREE.MeshBasicMaterial({ map: plateTexture, toneMapped: false });
  const bgMesh = new THREE.Mesh(bgGeo, bgMat);
  bgMesh.position.set(0, 0, -3.5);
  root.add(bgMesh);

  // 物理光照（柔和窗光 + 天空补光）
  const keyLight = new THREE.DirectionalLight(0xfff5e4, 2.3);
  keyLight.position.set(-4, 5, 6);
  root.add(keyLight);

  const rimLight = new THREE.DirectionalLight(0x8ecaff, 1.4);
  rimLight.position.set(5, 2, -2);
  root.add(rimLight);

  const amb = new THREE.AmbientLight(0xffffff, 0.85);
  root.add(amb);

  // 主视觉：3D 超薄拉丝金属玻璃主屏（略微偏左偏上，给上下文字留足呼吸空白）
  const mainScreen = createGlassDisplay({
    width: 4.10,
    height: 2.31,
    metalColor: 0xd6dde6,
    screenTexture: textbookUI.texture,
    emissiveIntensity: 0.96,
  });
  mainScreen.group.position.set(-0.46, 0.24, 0.15);
  mainScreen.group.rotation.set(0.025, 0.18, -0.006);
  root.add(mainScreen.group);

  // 前景悬浮 3D 磨砂玻璃卡片（错落景深）
  const card1 = createFloatingGlassCard({
    width: 1.54,
    height: 0.87,
    texture: makeBadgeCardTexture('16 册 · 1,840 页', '原页可检索可选字', '#1D7AFC', maxAnisotropy),
  });
  card1.position.set(2.15, 0.72, 1.05);
  card1.rotation.set(0.02, -0.22, 0.01);
  root.add(card1);

  const card2 = createFloatingGlassCard({
    width: 1.54,
    height: 0.87,
    texture: makeBadgeCardTexture('327 课例 · 1050 资源', '小学全 8 册智能学伴', '#1EA896', maxAnisotropy),
  });
  card2.position.set(2.26, -0.32, 1.28);
  card2.rotation.set(-0.02, -0.25, -0.01);
  root.add(card2);

  // 空气中极轻盈的柔光微粒
  const dust = createBokehDust({
    count: 55,
    bounds: [10, 5, 3],
    colorA: 0xfff6e0,
    colorB: 0xb7e2ff,
    size: 0.14,
    opacity: 0.36,
    seed: 202603,
  });
  dust.position.set(0, 0, 1.4);
  root.add(dust);

  return {
    root,
    grade: { vignette: 0.18, warmth: 0.03, grain: 0.011, bloomStrength: 0.16, exposure: 1.01 },
    update(localT, camera) {
      textbookUI.update(localT);
      const p = Math.min(1, Math.max(0, localT / 7.0));
      camera.position.set(0.18 - p * 0.24, 0.04, 7.65 - p * 0.42);
      camera.lookAt(0.15, 0.04, 0.2);

      // 呼吸感微悬浮
      mainScreen.group.position.y = 0.24 + Math.sin(localT * 0.9) * 0.025;
      card1.position.y = 0.72 + Math.sin(localT * 1.1 + 0.6) * 0.03;
      card2.position.y = -0.35 + Math.sin(localT * 1.05 + 1.8) * 0.03;
      dust.material.uniforms.uTime.value = localT;
    },
    renderHUD(hud, localT) {
      hud.className = 'theme-light';
      hud.innerHTML = `
        <div class="eyebrow">电子教材 · 课例资源 · 智能学伴</div>
        <div class="demo-badge">平台真实能力演示</div>
        <div class="hero-caption-box">
          <div class="hero-title">准备，从此从容不迫</div>
          <div class="hero-sub">16 册电子教材 · 327 课例 · 83 款教学工具</div>
        </div>
      `;
      animateHUD(hud, localT, 7.5);
    },
  };
}
