import * as THREE from 'three';
import { createBokehDust, createWaterShimmerPlane } from '../core/volumetrics.js';
import { easeOutCubic, clamp01 } from '../core/hudAnimator.js';

function createPearlBackdrop() {
  const geo = new THREE.PlaneGeometry(18, 10.2);
  const mat = new THREE.ShaderMaterial({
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
        vec3 warmEdge = vec3(0.915, 0.945, 0.978);
        vec3 goldGlow = vec3(1.0, 0.96, 0.88) * exp(-d * d * 5.2) * 0.08;
        vec3 col = mix(core, warmEdge, smoothstep(0.1, 0.85, d)) + goldGlow;
        gl_FragColor = vec4(col, 1.0);
      }
    `,
  });
  const m = new THREE.Mesh(geo, mat);
  m.position.set(0, 0, -4.0);
  return m;
}

export function buildShot09({ logoTexture, maxAnisotropy }) {
  const root = new THREE.Group();
  logoTexture.colorSpace = THREE.SRGBColorSpace;
  logoTexture.anisotropy = maxAnisotropy;

  root.add(createPearlBackdrop());

  const water = createWaterShimmerPlane({ width: 14, height: 4.5 });
  water.position.set(0, -1.75, -1.8);
  water.rotation.x = -0.35;
  root.add(water);

  const logoGeo = new THREE.PlaneGeometry(1.75, 1.75);
  const logoMat = new THREE.MeshBasicMaterial({
    map: logoTexture,
    transparent: true,
    opacity: 1.0,
    toneMapped: false,
  });
  const logoMesh = new THREE.Mesh(logoGeo, logoMat);
  logoMesh.position.set(0, 0.62, 0.2);
  root.add(logoMesh);

  const haloGeo = new THREE.PlaneGeometry(3.4, 3.4);
  const haloMat = new THREE.ShaderMaterial({
    transparent: true,
    depthWrite: false,
    uniforms: { uAlpha: { value: 1.0 } },
    vertexShader: /* glsl */`
      varying vec2 vUv;
      void main() { vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }
    `,
    fragmentShader: /* glsl */`
      uniform float uAlpha;
      varying vec2 vUv;
      void main() {
        float d = length(vUv - 0.5) * 2.0;
        float a = exp(-d * d * 3.8) * 0.24 * uAlpha;
        gl_FragColor = vec4(0.32, 0.66, 0.96, a);
      }
    `,
  });
  const halo = new THREE.Mesh(haloGeo, haloMat);
  halo.position.set(0, 0.62, 0.05);
  root.add(halo);

  const particles = createBokehDust({
    count: 160,
    bounds: [9.5, 4.8, 3.2],
    colorA: 0x3f9eff,
    colorB: 0xe6b45a,
    size: 0.13,
    opacity: 0.42,
    seed: 202609,
  });
  particles.position.set(0, 0.35, 0.3);
  root.add(particles);

  return {
    root,
    duration: 6.0,
    grade: { vignette: 0.10, warmth: 0.02, grain: 0.008, bloomStrength: 0.12, exposure: 1.0 },
    update(localT, camera) {
      // 前 2.2s 粒子从分散聚拢，Logo 优雅缩放淡入；后 2.5s 稳稳定格
      const logoP = easeOutCubic((localT - 0.35) / 1.5);
      logoMat.opacity = logoP;
      logoMesh.scale.setScalar(0.86 + logoP * 0.14);
      haloMat.uniforms.uAlpha.value = logoP;

      const converge = easeOutCubic(localT / 2.6);
      particles.scale.setScalar(1.35 - converge * 0.35);

      const camP = clamp01(localT / 4.2);
      camera.position.set(0, 0, 7.12 - easeOutCubic(camP) * 0.28);
      camera.lookAt(0, 0.1, 0);
      water.material.uniforms.uTime.value = localT;
      particles.material.uniforms.uTime.value = localT;
    },
    renderHUD(hud, localT) {
      hud.className = 'theme-light';
      const brandP = easeOutCubic((localT - 0.9) / 1.0);
      const ruleP = easeOutCubic((localT - 1.3) / 0.8);
      const sloganP = easeOutCubic((localT - 1.6) / 1.0);
      const urlP = easeOutCubic((localT - 2.1) / 0.9);
      hud.innerHTML = `
        <div class="finale-lockup">
          <div class="finale-brand" style="opacity:${brandP.toFixed(3)}; transform:translateY(${((1 - brandP) * 14).toFixed(1)}px)">信息科技学业测评平台</div>
          <div class="finale-rule" style="opacity:${ruleP.toFixed(3)}; transform:scaleX(${ruleP.toFixed(3)})"></div>
          <div class="finale-slogan" style="opacity:${sloganP.toFixed(3)}; transform:translateY(${((1 - sloganP) * 10).toFixed(1)}px)">光落之处 · 皆有回响</div>
          <div class="finale-url" style="opacity:${urlP.toFixed(3)}">xxkj.xsedu.net.cn</div>
        </div>
      `;
    },
  };
}
