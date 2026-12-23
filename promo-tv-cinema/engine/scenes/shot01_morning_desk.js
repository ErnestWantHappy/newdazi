import * as THREE from 'three';
import { createSunbeamMesh, createBokehDust } from '../core/volumetrics.js';
import { animateHUD } from '../core/hudAnimator.js';

export function buildShot01({ plateTexture, maxAnisotropy }) {
  const root = new THREE.Group();
  plateTexture.colorSpace = THREE.SRGBColorSpace;
  plateTexture.anisotropy = maxAnisotropy;

  // 微曲面 3D 实景银幕，营造真实摄影机纵深包裹感
  const bgGeo = new THREE.PlaneGeometry(13.8, 7.76, 24, 1);
  const pos = bgGeo.attributes.position;
  for (let i = 0; i < pos.count; i++) {
    const x = pos.getX(i);
    pos.setZ(i, -0.35 + (x * x) * 0.012);
  }
  bgGeo.computeVertexNormals();

  const bgMat = new THREE.MeshBasicMaterial({
    map: plateTexture,
    toneMapped: false,
  });
  const bgMesh = new THREE.Mesh(bgGeo, bgMat);
  bgMesh.position.set(0, 0, -2.6);
  root.add(bgMesh);

  // 多层斜射暖金丁达尔晨光光束
  const beams = [];
  const beamConfigs = [
    { x: -1.8, y: 0.7, z: -0.6, rot: -0.46, w: 3.6, h: 7.4, op: 0.24 },
    { x: 0.3,  y: 0.9, z: -0.3, rot: -0.42, w: 2.8, h: 7.0, op: 0.18 },
    { x: 2.2,  y: 0.5, z: -0.8, rot: -0.48, w: 3.2, h: 7.2, op: 0.15 },
  ];
  beamConfigs.forEach((cfg) => {
    const m = createSunbeamMesh({ width: cfg.w, height: cfg.h, color: 0xffdf9e, opacity: cfg.op });
    m.position.set(cfg.x, cfg.y, cfg.z);
    m.rotation.z = cfg.rot;
    root.add(m);
    beams.push(m);
  });

  // 浅景深漂浮暖金微尘粒子
  const dust = createBokehDust({
    count: 95,
    bounds: [9.5, 4.8, 3.2],
    colorA: 0xffe4ad,
    colorB: 0xfff3d8,
    size: 0.17,
    opacity: 0.62,
    seed: 202601,
  });
  dust.position.set(0, 0, 0.2);
  root.add(dust);

  return {
    root,
    grade: { vignette: 0.38, warmth: 0.065, grain: 0.017, bloomStrength: 0.24, exposure: 1.03 },
    update(localT, camera) {
      // 缓慢前推电影运镜
      const p = Math.min(1, Math.max(0, localT / 6.0));
      camera.position.set(-0.18 + p * 0.26, -0.06 + p * 0.08, 7.6 - p * 0.72);
      camera.lookAt(0, 0, -1.2);
      beams.forEach((b, idx) => { b.material.uniforms.uTime.value = localT + idx * 1.3; });
      dust.material.uniforms.uTime.value = localT;
    },
    renderHUD(hud, localT) {
      hud.className = '';
      hud.innerHTML = `
        <div class="eyebrow">07:40 · 清晨教室</div>
        <div class="hero-caption-box">
          <div class="hero-title">每一堂四十分钟的课</div>
          <div class="hero-sub">都藏着一次小小的出发</div>
        </div>
      `;
      animateHUD(hud, localT, 6.5);
    },
  };
}
