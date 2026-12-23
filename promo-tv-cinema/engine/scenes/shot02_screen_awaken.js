import * as THREE from 'three';
import { createGlassDisplay } from '../core/deviceRig.js';
import { createSunbeamMesh, createBokehDust } from '../core/volumetrics.js';
import { animateHUD, easeOutCubic } from '../core/hudAnimator.js';

export function buildShot02({ plateTexture, awakenUI, maxAnisotropy }) {
  const root = new THREE.Group();
  plateTexture.colorSpace = THREE.SRGBColorSpace;
  plateTexture.anisotropy = maxAnisotropy;

  const bgMat = new THREE.MeshBasicMaterial({ map: plateTexture, toneMapped: false });
  const bgMesh = new THREE.Mesh(new THREE.PlaneGeometry(15.6, 8.78), bgMat);
  bgMesh.position.set(0, 0, -3.6);
  root.add(bgMesh);

  const cyanKey = new THREE.DirectionalLight(0x62b8ff, 2.2);
  cyanKey.position.set(-4, 4, 5);
  root.add(cyanKey);
  const goldRim = new THREE.DirectionalLight(0xffcf88, 1.5);
  goldRim.position.set(4, 2, 2);
  root.add(goldRim);
  root.add(new THREE.AmbientLight(0x8aaad4, 0.6));

  const display = createGlassDisplay({
    width: 4.35,
    height: 2.45,
    metalColor: 0x3b495e,
    screenTexture: awakenUI.texture,
    emissiveIntensity: 0.96,
  });
  display.group.position.set(0, 0.24, 0.2);
  root.add(display.group);

  // 一束横扫屏幕的青金流光
  const sweepBeam = createSunbeamMesh({ width: 2.2, height: 7.5, color: 0x74d4ff, opacity: 0.22 });
  sweepBeam.position.set(-3.0, 0.3, 1.1);
  sweepBeam.rotation.z = -0.32;
  root.add(sweepBeam);

  const dust = createBokehDust({
    count: 65,
    bounds: [10, 5, 3.5],
    colorA: 0x6ac8ff,
    colorB: 0xffe0a6,
    size: 0.14,
    opacity: 0.45,
    seed: 202602,
  });
  dust.position.set(0, 0, 0.8);
  root.add(dust);

  return {
    root,
    duration: 6.5,
    grade: { vignette: 0.34, warmth: 0.03, grain: 0.014, bloomStrength: 0.22, exposure: 1.03 },
    update(localT, camera) {
      awakenUI.update(localT);
      const p = easeOutCubic(localT / 5.5);
      // 3D 屏从微斜缓缓转正
      display.group.rotation.set(0.04 * (1 - p), -0.32 * (1 - p), 0);
      display.group.position.y = 0.24 + Math.sin(localT * 0.8) * 0.02;
      sweepBeam.position.x = -3.8 + (localT / 6.5) * 7.6;
      camera.position.set(0, 0.05, 7.6 - (localT / 6.5) * 0.65);
      camera.lookAt(0, 0.08, 0.1);
      sweepBeam.material.uniforms.uTime.value = localT;
      dust.material.uniforms.uTime.value = localT;
    },
    renderHUD(hud, localT) {
      hud.className = '';
      hud.innerHTML = `
        <div class="eyebrow">信息科技学业测评平台</div>
        <div class="hero-caption-box center">
          <div class="hero-title">让教与学，轻盈同频</div>
          <div class="hero-sub">教 · 学 · 练 · 评 · 研 一体化云端平台</div>
        </div>
      `;
      animateHUD(hud, localT, 6.5);
    },
  };
}
