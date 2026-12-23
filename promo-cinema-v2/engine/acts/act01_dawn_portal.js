import * as THREE from 'three';
import { createMirrorFloor } from '../core/mirrorFloor.js';
import { createSunbeamMesh, createBokehDust } from '../core/volumetrics.js';
import { showMinimalCaption, easeOutCubic, clamp01 } from '../core/hudAnimator.js';

export function buildAct01({ textbookTextures, maxAnisotropy }) {
  const root = new THREE.Group();
  root.add(createMirrorFloor({ width: 90, depth: 120, y: -1.65, texSize: 1024, tintOpacity: 0.66 }));

  const keyLight = new THREE.DirectionalLight(0xffdca0, 2.0);
  keyLight.position.set(4, 10, -24);
  root.add(keyLight);
  root.add(new THREE.AmbientLight(0x28426a, 0.75));

  // 自定义 GLSL 海天破晓大气散射穹顶（彻底替代生硬黄球）
  const skyGeo = new THREE.PlaneGeometry(110, 56);
  const skyMat = new THREE.ShaderMaterial({
    depthWrite: false,
    uniforms: { uDawn: { value: 0.25 } },
    vertexShader: /* glsl */`
      varying vec2 vUv;
      void main() { vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }
    `,
    fragmentShader: /* glsl */`
      uniform float uDawn;
      varying vec2 vUv;
      void main() {
        vec2 c = vec2(0.5, 0.26);
        float d = length((vUv - c) * vec2(1.4, 2.2));
        vec3 deepNight = vec3(0.018, 0.038, 0.085);
        vec3 horizonBlue = vec3(0.055, 0.145, 0.265);
        vec3 sky = mix(horizonBlue, deepNight, smoothstep(0.18, 0.85, vUv.y));

        // 真实柔和太阳光晕 + 大气暖金散射（无硬圆边缘）
        float sunCore = exp(-d * d * 28.0) * (0.30 + uDawn * 0.42);
        float sunCorona = exp(-d * d * 4.5) * (0.18 + uDawn * 0.30);
        float horizonGlow = exp(-pow((vUv.y - 0.24) * 5.2, 2.0)) * exp(-pow((vUv.x - 0.5) * 2.0, 2.0)) * (0.14 + uDawn * 0.24);
        vec3 warm = vec3(1.0, 0.82, 0.52) * sunCore + vec3(0.95, 0.64, 0.34) * (sunCorona + horizonGlow);
        gl_FragColor = vec4(sky + warm, 1.0);
      }
    `,
  });
  const sky = new THREE.Mesh(skyGeo, skyMat);
  sky.position.set(0, 7.5, -52);
  root.add(sky);

  // 12 扇冷青磨砂建筑玻璃电子教材光门，退居走廊两翼，形成优雅对称折射序列
  const pGeo = new THREE.PlaneGeometry(2.8, 3.9);
  const edgeGeo = new THREE.EdgesGeometry(new THREE.BoxGeometry(2.84, 3.94, 0.05));
  const edgeMat = new THREE.LineBasicMaterial({ color: 0x76b8f5, transparent: true, opacity: 0.36 });

  for (let i = 0; i < 12; i++) {
    const tex = textbookTextures[i % Math.max(1, textbookTextures.length)];
    if (tex) {
      tex.colorSpace = THREE.SRGBColorSpace;
      tex.anisotropy = maxAnisotropy;
    }
    const g = new THREE.Group();
    const mat = new THREE.MeshStandardMaterial({
      map: tex || null,
      color: 0x6ea4d8,
      roughness: 0.35,
      metalness: 0.15,
      transparent: true,
      opacity: 0.36,
      side: THREE.DoubleSide,
    });
    g.add(new THREE.Mesh(pGeo, mat));
    g.add(new THREE.LineSegments(edgeGeo, edgeMat));

    const side = i % 2 === 0 ? -1 : 1;
    g.position.set(side * (3.65 + (i % 3) * 0.65), 0.75, -6.0 - i * 3.1);
    g.rotation.y = -side * 0.44;
    root.add(g);
  }

  const beams = [];
  for (let i = 0; i < 4; i++) {
    const b = createSunbeamMesh({ width: 5.0, height: 13.0, color: 0xffd796, opacity: 0.16 });
    b.position.set(-2.0 + i * 1.4, 3.5, -12 - i * 8);
    b.rotation.z = -0.36;
    root.add(b);
    beams.push(b);
  }

  const dust = createBokehDust({
    count: 190,
    bounds: [16, 7, 46],
    colorA: 0xffe4ad,
    colorB: 0x7bc8ff,
    size: 0.16,
    opacity: 0.48,
    seed: 1001,
  });
  dust.position.set(0, 0.8, -22);
  root.add(dust);

  const camCurve = new THREE.CatmullRomCurve3([
    new THREE.Vector3(0.0, -0.75, 4.5),
    new THREE.Vector3(0.28, -0.35, -6.5),
    new THREE.Vector3(-0.24, 0.05, -18.5),
    new THREE.Vector3(0.12, 0.30, -31.5),
    new THREE.Vector3(0.0, 0.45, -40.0),
  ]);

  return {
    root,
    duration: 12.6,
    grade: { vignette: 0.36, warmth: 0.05, grain: 0.014, bloomStrength: 0.24, exposure: 1.02 },
    update(localT, camera) {
      const p = clamp01(localT / 12.4);
      const easeP = 0.06 + 0.94 * (p * 0.8 + easeOutCubic(p) * 0.2);
      const camPos = camCurve.getPoint(Math.min(0.99, easeP));
      const lookPos = camCurve.getPoint(Math.min(1.0, easeP + 0.06));
      camera.position.copy(camPos);
      camera.lookAt(lookPos.x * 0.35, lookPos.y + 0.12, lookPos.z - 8.0);
      camera.rotation.z = Math.sin(localT * 0.45) * 0.022;

      skyMat.uniforms.uDawn.value = 0.22 + easeOutCubic(localT / 11.5) * 0.85;
      beams.forEach((b, idx) => { b.material.uniforms.uTime.value = localT + idx * 1.4; });
      dust.material.uniforms.uTime.value = localT;
    },
    renderHUD(hud, localT) {
      if (localT >= 2.2 && localT <= 5.6) {
        showMinimalCaption(hud, localT, 2.2, 5.6, '一切改变，都从一束微光开始');
      } else if (localT >= 7.2 && localT <= 11.8) {
        showMinimalCaption(hud, localT, 7.2, 11.8, '当技术真正走进每一堂课', '16 册电子教材 · 1,840 页原页数字化');
      } else {
        hud.innerHTML = '';
      }
    },
  };
}
