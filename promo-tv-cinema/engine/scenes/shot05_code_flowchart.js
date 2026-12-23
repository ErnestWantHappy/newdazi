import * as THREE from 'three';
import { createGlassDisplay } from '../core/deviceRig.js';
import { createBokehDust } from '../core/volumetrics.js';
import { animateHUD } from '../core/hudAnimator.js';

export function buildShot05({ plateTexture, pythonUI, flowchartUI, maxAnisotropy }) {
  const root = new THREE.Group();
  plateTexture.colorSpace = THREE.SRGBColorSpace;
  plateTexture.anisotropy = maxAnisotropy;

  // 暗调棚拍奢华底板
  const bgGeo = new THREE.PlaneGeometry(15.6, 8.78);
  const bgMat = new THREE.MeshBasicMaterial({ map: plateTexture, toneMapped: false });
  const bgMesh = new THREE.Mesh(bgGeo, bgMat);
  bgMesh.position.set(0, 0, -3.6);
  root.add(bgMesh);

  // 轮廓光与冷暖双色棚拍布光
  const cyanRim = new THREE.DirectionalLight(0x4fc3ff, 2.2);
  cyanRim.position.set(-5, 4, 3);
  root.add(cyanRim);

  const amberRim = new THREE.DirectionalLight(0xffbe6b, 1.6);
  amberRim.position.set(5, 3, 2);
  root.add(amberRim);

  const amb = new THREE.AmbientLight(0x88aadd, 0.55);
  root.add(amb);

  // V字环抱双屏布局：左主屏 Python 交互终端，右主屏 画程流程图 + 实时打字榜
  const leftScreen = createGlassDisplay({
    width: 3.32,
    height: 1.87,
    metalColor: 0x3b485c,
    screenTexture: pythonUI.texture,
    emissiveIntensity: 0.96,
  });
  leftScreen.group.position.set(-1.82, 0.28, 0.35);
  leftScreen.group.rotation.set(0.02, 0.21, 0);
  root.add(leftScreen.group);

  const rightScreen = createGlassDisplay({
    width: 3.32,
    height: 1.87,
    metalColor: 0x3b485c,
    screenTexture: flowchartUI.texture,
    emissiveIntensity: 0.96,
  });
  rightScreen.group.position.set(1.82, 0.28, 0.35);
  rightScreen.group.rotation.set(0.02, -0.21, 0);
  root.add(rightScreen.group);

  // 镜面桌面微倒影（翻转弱透明屏幕投影，极有苹果发布会感）
  const reflMatL = new THREE.MeshBasicMaterial({
    map: pythonUI.texture,
    transparent: true,
    opacity: 0.13,
    toneMapped: false,
  });
  const reflL = new THREE.Mesh(new THREE.PlaneGeometry(3.32, 1.87), reflMatL);
  reflL.position.set(-1.82, -1.70, 0.32);
  reflL.rotation.set(0.02, 0.21, 0);
  reflL.scale.y = -0.62;
  root.add(reflL);

  const reflMatR = new THREE.MeshBasicMaterial({
    map: flowchartUI.texture,
    transparent: true,
    opacity: 0.13,
    toneMapped: false,
  });
  const reflR = new THREE.Mesh(new THREE.PlaneGeometry(3.32, 1.87), reflMatR);
  reflR.position.set(1.82, -1.70, 0.32);
  reflR.rotation.set(0.02, -0.21, 0);
  reflR.scale.y = -0.62;
  root.add(reflR);

  // 微光数据流粒子
  const dust = createBokehDust({
    count: 75,
    bounds: [11, 5, 4],
    colorA: 0x52c4ff,
    colorB: 0xffc878,
    size: 0.14,
    opacity: 0.45,
    seed: 202605,
  });
  dust.position.set(0, 0, 0.8);
  root.add(dust);

  return {
    root,
    grade: { vignette: 0.34, warmth: 0.025, grain: 0.015, bloomStrength: 0.24, exposure: 1.02 },
    update(localT, camera) {
      pythonUI.update(localT);
      flowchartUI.update(localT);
      const p = Math.min(1, Math.max(0, localT / 8.0));
      camera.position.set(-0.2 + p * 0.4, 0.08, 7.35 - p * 0.40);
      camera.lookAt(0, 0.04, 0.2);

      const bob = Math.sin(localT * 0.85) * 0.02;
      leftScreen.group.position.y = 0.28 + bob;
      rightScreen.group.position.y = 0.28 - bob;
      dust.material.uniforms.uTime.value = localT;
    },
    renderHUD(hud, localT) {
      hud.className = '';
      hud.innerHTML = `
        <div class="eyebrow">Python 交互终端 · 画程流程图 · 物联网实验</div>
        <div class="demo-badge">全化名演示数据 · 规则判题</div>
        <div class="hero-caption-box center">
          <div class="hero-title">看见思维的形状</div>
          <div class="hero-sub">在代码里验证猜想 · 在实践中留下印记</div>
        </div>
      `;
      animateHUD(hud, localT, 8.5);
    },
  };
}
