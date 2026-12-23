import * as THREE from 'three';
import { createGlassDisplay } from '../core/deviceRig.js';
import { createBokehDust } from '../core/volumetrics.js';
import { animateHUD, easeOutCubic } from '../core/hudAnimator.js';

export function buildShot07({ plateTexture, analyticsUI, maxAnisotropy }) {
  const root = new THREE.Group();
  plateTexture.colorSpace = THREE.SRGBColorSpace;
  plateTexture.anisotropy = maxAnisotropy;

  const bgMat = new THREE.MeshBasicMaterial({ map: plateTexture, toneMapped: false });
  const bgMesh = new THREE.Mesh(new THREE.PlaneGeometry(15.6, 8.78), bgMat);
  bgMesh.position.set(0, 0, -3.6);
  root.add(bgMesh);

  const key = new THREE.DirectionalLight(0x74bfff, 2.0);
  key.position.set(-4, 4, 4);
  root.add(key);
  const gold = new THREE.DirectionalLight(0xffcf78, 1.8);
  gold.position.set(4, 2, 3);
  root.add(gold);
  root.add(new THREE.AmbientLight(0x88aadd, 0.55));

  // 主屏：班级对比 + 个人成长曲线
  const mainScreen = createGlassDisplay({
    width: 4.15,
    height: 2.34,
    metalColor: 0x3b485c,
    screenTexture: analyticsUI.texture,
    emissiveIntensity: 0.96,
  });
  mainScreen.group.position.set(-0.42, 0.25, 0.25);
  mainScreen.group.rotation.set(0.02, 0.16, 0);
  root.add(mainScreen.group);

  // 右侧 3D 班级星点阵列，突出其中一颗被点亮的金色个体坐标
  const starGroup = new THREE.Group();
  starGroup.position.set(2.35, 0.25, 0.75);
  root.add(starGroup);

  const starMat = new THREE.MeshBasicMaterial({ color: 0x62b4ff, transparent: true, opacity: 0.55 });
  const starGeo = new THREE.SphereGeometry(0.036, 12, 12);
  let seed = 707;
  const rand = () => { seed = (seed * 1664525 + 1013904223) >>> 0; return seed / 4294967296; };
  for (let i = 0; i < 36; i++) {
    const m = new THREE.Mesh(starGeo, starMat);
    m.position.set((rand() - 0.5) * 1.5, (rand() - 0.5) * 1.6, (rand() - 0.5) * 1.2);
    starGroup.add(m);
  }

  // 高亮金色个体星点 + 光环
  const heroStar = new THREE.Mesh(
    new THREE.SphereGeometry(0.075, 20, 20),
    new THREE.MeshBasicMaterial({ color: 0xffd478 })
  );
  heroStar.position.set(0, 0.1, 0.35);
  starGroup.add(heroStar);

  const ring = new THREE.Mesh(
    new THREE.RingGeometry(0.14, 0.17, 48),
    new THREE.MeshBasicMaterial({ color: 0xffd478, side: THREE.DoubleSide, transparent: true, opacity: 0.85 })
  );
  ring.position.copy(heroStar.position);
  starGroup.add(ring);

  const dust = createBokehDust({
    count: 75,
    bounds: [11, 5, 4],
    colorA: 0xffd27a,
    colorB: 0x5ab8ff,
    size: 0.14,
    opacity: 0.45,
    seed: 202607,
  });
  dust.position.set(0, 0, 0.8);
  root.add(dust);

  return {
    root,
    duration: 7.5,
    grade: { vignette: 0.32, warmth: 0.035, grain: 0.014, bloomStrength: 0.24, exposure: 1.03 },
    update(localT, camera) {
      analyticsUI.update(localT);
      const p = easeOutCubic(localT / 7.0);
      camera.position.set(-0.15 + p * 0.30, 0.06, 7.5 - p * 0.52);
      camera.lookAt(0.1, 0.08, 0.2);

      starGroup.rotation.y = localT * 0.18;
      const pulse = 1.0 + Math.sin(localT * 3.0) * 0.12;
      ring.scale.setScalar(pulse);
      ring.lookAt(camera.position);
      mainScreen.group.position.y = 0.25 + Math.sin(localT * 0.85) * 0.02;
      dust.material.uniforms.uTime.value = localT;
    },
    renderHUD(hud, localT) {
      hud.className = '';
      hud.innerHTML = `
        <div class="eyebrow">多维学情 · 拓展班学情 · 个体成长轨迹</div>
        <div class="demo-badge">全化名演示数据</div>
        <div class="hero-caption-box">
          <div class="hero-title">看见每一个孩子独一无二的成长</div>
          <div class="hero-sub">分数之外 · 记录每一次进步的足迹</div>
        </div>
      `;
      animateHUD(hud, localT, 7.5);
    },
  };
}
