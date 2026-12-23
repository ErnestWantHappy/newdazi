import * as THREE from 'three';
import { createGlassDisplay } from '../core/deviceRig.js';
import { createBokehDust } from '../core/volumetrics.js';
import { animateHUD } from '../core/hudAnimator.js';

export function buildShot06({ plateTexture, gradingUI, maxAnisotropy }) {
  const root = new THREE.Group();
  plateTexture.colorSpace = THREE.SRGBColorSpace;
  plateTexture.anisotropy = maxAnisotropy;

  const bgMat = new THREE.MeshBasicMaterial({ map: plateTexture, toneMapped: false });
  const bgMesh = new THREE.Mesh(new THREE.PlaneGeometry(15.2, 8.55), bgMat);
  bgMesh.position.set(0, 0, -3.5);
  root.add(bgMesh);

  const warmKey = new THREE.DirectionalLight(0xffe7c2, 2.3);
  warmKey.position.set(-4, 5, 5);
  root.add(warmKey);
  root.add(new THREE.AmbientLight(0xffffff, 0.85));

  const mainScreen = createGlassDisplay({
    width: 4.10,
    height: 2.31,
    metalColor: 0xd8cfc2,
    screenTexture: gradingUI.texture,
    emissiveIntensity: 0.96,
  });
  mainScreen.group.position.set(0, 0.30, 0.2);
  mainScreen.group.rotation.set(0.02, -0.08, 0);
  root.add(mainScreen.group);

  const dust = createBokehDust({
    count: 65,
    bounds: [10, 5, 3],
    colorA: 0xffd999,
    colorB: 0xfff4de,
    size: 0.16,
    opacity: 0.45,
    seed: 202606,
  });
  dust.position.set(0, 0, 1.1);
  root.add(dust);

  return {
    root,
    duration: 7.5,
    grade: { vignette: 0.20, warmth: 0.045, grain: 0.011, bloomStrength: 0.16, exposure: 1.02 },
    update(localT, camera) {
      gradingUI.update(localT);
      const p = Math.min(1, Math.max(0, localT / 7.5));
      camera.position.set(0.16 - p * 0.24, 0.04, 7.55 - p * 0.45);
      camera.lookAt(0, 0.08, 0.1);
      mainScreen.group.rotation.y = -0.10 + p * 0.14;
      mainScreen.group.position.y = 0.30 + Math.sin(localT * 0.8) * 0.02;
      dust.material.uniforms.uTime.value = localT;
    },
    renderHUD(hud, localT) {
      hud.className = 'theme-light';
      hud.innerHTML = `
        <div class="eyebrow">多格式高清预览 · AI 辅助建议 · 教师确认</div>
        <div class="demo-badge">全化名演示数据 · 教师确认后记入成绩</div>
        <div class="hero-caption-box">
          <div class="hero-title">每一份作品，都值得认真回应</div>
          <div class="hero-sub">智能分担繁琐 · 教师目光把关温度</div>
        </div>
      `;
      animateHUD(hud, localT, 7.5);
    },
  };
}
