import * as THREE from 'three';
import { createEnergyRibbonMaterial, createBokehDust } from '../core/volumetrics.js';
import { showMinimalCaption, easeInOutCubic, easeOutCubic } from '../core/hudAnimator.js';

export function buildAct05() {
  const root = new THREE.Group();

  // 深空破晓大气散射穹顶（从深蓝星夜渐亮至海天破晓暖金光门）
  const skyGeo = new THREE.PlaneGeometry(90, 50);
  const skyMat = new THREE.ShaderMaterial({
    depthWrite: false,
    uniforms: { uDawn: { value: 0.0 } },
    vertexShader: /* glsl */`
      varying vec2 vUv;
      void main() { vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }
    `,
    fragmentShader: /* glsl */`
      uniform float uDawn;
      varying vec2 vUv;
      void main() {
        vec3 nightTop = vec3(0.015, 0.032, 0.075);
        vec3 nightHor = vec3(0.045, 0.115, 0.225);
        vec3 col = mix(nightHor, nightTop, smoothstep(0.15, 0.88, vUv.y));
        vec2 c = vec2(0.5, 0.36);
        float d = length((vUv - c) * vec2(1.2, 2.0));
        float glow = exp(-d * d * 4.5) * (0.12 + uDawn * 0.44);
        float core = exp(-d * d * 24.0) * uDawn * 0.45;
        col += vec3(0.95, 0.72, 0.42) * glow + vec3(1.0, 0.92, 0.78) * core;
        gl_FragColor = vec4(col, 1.0);
      }
    `,
  });
  const sky = new THREE.Mesh(skyGeo, skyMat);
  sky.position.set(0, 2.0, -34);
  root.add(sky);

  // 4 股有机 S 型三维空间 GPU 粒子星河（共 14,000 颗粒子：作品青蓝 / 数据暖金 / 反馈琥珀 / 教研莹白）
  const pCount = 14000;
  const pGeo = new THREE.BufferGeometry();
  const aStream = new Float32Array(pCount);
  const aT = new Float32Array(pCount);
  const aSpread = new Float32Array(pCount * 3);
  const aSize = new Float32Array(pCount);
  const colors = new Float32Array(pCount * 3);
  const pos = new Float32Array(pCount * 3);

  const palette = [
    new THREE.Color(0x46b8ff), // 作品青蓝
    new THREE.Color(0xffd068), // 数据暖金
    new THREE.Color(0xff9a52), // 反馈琥珀
    new THREE.Color(0xeef6ff), // 教研莹白
  ];
  let seed = 505;
  const rand = () => { seed = (seed * 1664525 + 1013904223) >>> 0; return seed / 4294967296; };

  for (let i = 0; i < pCount; i++) {
    const stream = i % 4;
    aStream[i] = stream;
    aT[i] = rand();
    aSpread[i * 3 + 0] = (rand() - 0.5) * 2.2;
    aSpread[i * 3 + 1] = (rand() - 0.5) * 1.4;
    aSpread[i * 3 + 2] = (rand() - 0.5) * 2.2;
    aSize[i] = 0.5 + rand() * 1.8;
    const c = palette[stream];
    colors[i * 3 + 0] = c.r;
    colors[i * 3 + 1] = c.g;
    colors[i * 3 + 2] = c.b;
  }
  pGeo.setAttribute('position', new THREE.BufferAttribute(pos, 3));
  pGeo.setAttribute('aStream', new THREE.BufferAttribute(aStream, 1));
  pGeo.setAttribute('aT', new THREE.BufferAttribute(aT, 1));
  pGeo.setAttribute('aSpread', new THREE.BufferAttribute(aSpread, 3));
  pGeo.setAttribute('aSize', new THREE.BufferAttribute(aSize, 1));
  pGeo.setAttribute('aColor', new THREE.BufferAttribute(colors, 3));

  const pMat = new THREE.ShaderMaterial({
    transparent: true,
    depthWrite: false,
    blending: THREE.AdditiveBlending,
    uniforms: {
      uTime: { value: 0 },
      uConverge: { value: 0 },
    },
    vertexShader: /* glsl */`
      attribute float aStream;
      attribute float aT;
      attribute vec3 aSpread;
      attribute float aSize;
      attribute vec3 aColor;
      uniform float uTime;
      uniform float uConverge;
      varying vec3 vColor;
      void main() {
        vColor = aColor;
        float t = fract(aT + uTime * 0.08);
        float baseAng = aStream * 1.5707963;
        float twist = baseAng + t * 4.2 + sin(t * 6.28 + aStream) * 0.45;
        float radius = mix(11.5 * (1.0 - t * 0.78), 0.5 + (1.0 - t) * 2.4, uConverge);
        vec3 p = vec3(
          cos(twist) * radius + aSpread.x * (1.0 - t * 0.55),
          -3.6 + t * 5.4 + sin(t * 5.0 + aStream) * 0.65 + aSpread.y * (1.0 - t * 0.5),
          sin(twist) * radius - 5.0 - t * 10.0 + aSpread.z * (1.0 - t * 0.55)
        );
        vec4 mv = modelViewMatrix * vec4(p, 1.0);
        gl_PointSize = (30.0 * aSize) / max(1.0, -mv.z);
        gl_Position = projectionMatrix * mv;
      }
    `,
    fragmentShader: /* glsl */`
      varying vec3 vColor;
      void main() {
        float d = length(gl_PointCoord - 0.5) * 2.0;
        float a = exp(-d * d * 3.6) * smoothstep(1.0, 0.2, d) * 0.72;
        gl_FragColor = vec4(vColor, a);
      }
    `,
  });
  root.add(new THREE.Points(pGeo, pMat));

  // 4 组有机 S 型极光流光丝带（每组 3 条，共 12 条，绝非僵硬圆锥）
  const ribbons = [];
  const streamCols = [0x46b8ff, 0xffd068, 0xff9a52, 0xd8ecff];
  for (let s = 0; s < 4; s++) {
    for (let k = 0; k < 3; k++) {
      const pts = [];
      const baseA = s * Math.PI * 0.5 + (k - 1) * 0.16;
      for (let i = 0; i <= 28; i++) {
        const t = i / 28;
        const twist = baseA + t * 4.0 + Math.sin(t * 6.28 + s) * 0.42;
        const r = 10.5 * (1.0 - t * 0.82) + (k - 1) * 0.45;
        pts.push(new THREE.Vector3(
          Math.cos(twist) * r,
          -3.5 + t * 5.3 + Math.sin(t * 5.0 + s) * 0.6,
          Math.sin(twist) * r - 5.0 - t * 10.0
        ));
      }
      const curve = new THREE.CatmullRomCurve3(pts);
      const mat = createEnergyRibbonMaterial({ color: streamCols[s], speed: 0.48 + k * 0.08, opacity: 0.78 });
      root.add(new THREE.Mesh(new THREE.TubeGeometry(curve, 64, 0.036, 6, false), mat));
      ribbons.push(mat);
    }
  }

  const dust = createBokehDust({ count: 160, bounds: [26, 12, 22], colorA: 0xffd584, colorB: 0x62c4ff, size: 0.18, opacity: 0.40, seed: 5005 });
  dust.position.set(0, 0.5, -5);
  root.add(dust);

  return {
    root,
    duration: 12.6,
    grade: { vignette: 0.30, warmth: 0.05, grain: 0.013, bloomStrength: 0.26, exposure: 1.04 },
    update(localT, camera) {
      const p = easeInOutCubic(localT / 12.4);
      pMat.uniforms.uTime.value = localT;
      pMat.uniforms.uConverge.value = p * 0.85;
      skyMat.uniforms.uDawn.value = easeOutCubic((localT - 3.0) / 8.8);
      ribbons.forEach((r) => {
        r.uniforms.uTime.value = localT;
        r.uniforms.uProgress.value = easeOutCubic(localT / 4.8);
      });
      dust.material.uniforms.uTime.value = localT;

      camera.position.set(Math.sin(p * 1.6) * 3.8, -0.8 + p * 2.2, 11.2 - p * 6.5);
      camera.lookAt(0, 0.6, -9.0);
    },
    renderHUD(hud, localT) {
      showMinimalCaption(hud, localT, 1.2, 10.6, '作品、数据、反馈与教研，织就生生不息的教育生态');
    },
  };
}
