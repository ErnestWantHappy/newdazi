import * as THREE from 'three';
import { createBokehDust, createWaterShimmerPlane } from '../core/volumetrics.js';
import { easeOutCubic, clamp01 } from '../core/hudAnimator.js';

export function buildAct06({ logoTexture, maxAnisotropy }) {
  const root = new THREE.Group();
  logoTexture.colorSpace = THREE.SRGBColorSpace;
  logoTexture.anisotropy = maxAnisotropy;

  // 温润珍珠暖白丝绒晨光背景
  const skyGeo = new THREE.PlaneGeometry(24, 14);
  const skyMat = new THREE.ShaderMaterial({
    depthWrite: false,
    uniforms: {},
    vertexShader: /* glsl */`
      varying vec2 vUv;
      void main() { vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }
    `,
    fragmentShader: /* glsl */`
      varying vec2 vUv;
      void main() {
        vec2 c = vUv - vec2(0.5, 0.56);
        float d = length(c);
        vec3 core = vec3(0.985, 0.988, 0.994);
        vec3 edge = vec3(0.910, 0.942, 0.976);
        vec3 gold = vec3(1.0, 0.96, 0.88) * exp(-d * d * 5.2) * 0.08;
        gl_FragColor = vec4(mix(core, edge, smoothstep(0.1, 0.85, d)) + gold, 1.0);
      }
    `,
  });
  const sky = new THREE.Mesh(skyGeo, skyMat);
  sky.position.set(0, 0, -4.5);
  root.add(sky);

  const water = createWaterShimmerPlane({ width: 16, height: 5 });
  water.position.set(0, -1.85, -1.8);
  water.rotation.x = -0.35;
  root.add(water);

  const logoMat = new THREE.MeshBasicMaterial({
    map: logoTexture,
    transparent: true,
    opacity: 0,
    toneMapped: false,
  });
  const logoMesh = new THREE.Mesh(new THREE.PlaneGeometry(1.9, 1.9), logoMat);
  logoMesh.position.set(0, 0.65, 0.2);
  root.add(logoMesh);

  const haloMat = new THREE.ShaderMaterial({
    transparent: true,
    depthWrite: false,
    uniforms: { uAlpha: { value: 0 } },
    vertexShader: /* glsl */`
      varying vec2 vUv;
      void main() { vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }
    `,
    fragmentShader: /* glsl */`
      uniform float uAlpha;
      varying vec2 vUv;
      void main() {
        float d = length(vUv - 0.5) * 2.0;
        gl_FragColor = vec4(0.32, 0.66, 0.96, exp(-d * d * 3.8) * 0.24 * uAlpha);
      }
    `,
  });
  const halo = new THREE.Mesh(new THREE.PlaneGeometry(3.6, 3.6), haloMat);
  halo.position.set(0, 0.65, 0.05);
  root.add(halo);

  const particles = createBokehDust({
    count: 180,
    bounds: [10, 5.2, 3.5],
    colorA: 0x3f9eff,
    colorB: 0xe6b45a,
    size: 0.14,
    opacity: 0.42,
    seed: 6006,
  });
  particles.position.set(0, 0.35, 0.3);
  root.add(particles);

  return {
    root,
    duration: 10.0,
    grade: { vignette: 0.10, warmth: 0.02, grain: 0.008, bloomStrength: 0.12, exposure: 1.0 },
    update(localT, camera) {
      const logoP = easeOutCubic((localT - 0.5) / 1.8);
      logoMat.opacity = logoP;
      logoMesh.scale.setScalar(0.84 + logoP * 0.16);
      haloMat.uniforms.uAlpha.value = logoP;

      const conv = easeOutCubic(localT / 3.2);
      particles.scale.setScalar(1.4 - conv * 0.4);
      camera.position.set(0, 0, 7.2 - easeOutCubic(clamp01(localT / 5.5)) * 0.32);
      camera.lookAt(0, 0.1, 0);
      water.material.uniforms.uTime.value = localT;
      particles.material.uniforms.uTime.value = localT;
    },
    renderHUD(hud, localT) {
      const bP = easeOutCubic((localT - 1.4) / 1.2);
      const rP = easeOutCubic((localT - 2.0) / 1.0);
      const sP = easeOutCubic((localT - 2.4) / 1.2);
      const uP = easeOutCubic((localT - 3.0) / 1.0);
      hud.innerHTML = `
        <div class="finale-lockup">
          <div class="finale-brand" style="opacity:${bP.toFixed(3)}; transform:translateY(${((1 - bP) * 1.4).toFixed(2)}vh)">信息科技学业测评平台</div>
          <div class="finale-rule" style="opacity:${rP.toFixed(3)}; transform:scaleX(${rP.toFixed(3)})"></div>
          <div class="finale-slogan" style="opacity:${sP.toFixed(3)}; transform:translateY(${((1 - sP) * 1.0).toFixed(2)}vh)">光落之处 · 皆有回响</div>
          <div class="finale-url" style="opacity:${uP.toFixed(3)}">xxkj.xsedu.net.cn</div>
        </div>
      `;
    },
  };
}
