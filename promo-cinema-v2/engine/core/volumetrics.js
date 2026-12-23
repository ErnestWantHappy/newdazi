import * as THREE from 'three';

export function createSunbeamMesh({ width = 5.0, height = 10.0, color = 0xffdca0, opacity = 0.24 } = {}) {
  const geo = new THREE.PlaneGeometry(width, height, 1, 1);
  const mat = new THREE.ShaderMaterial({
    transparent: true,
    depthWrite: false,
    blending: THREE.AdditiveBlending,
    side: THREE.DoubleSide,
    uniforms: {
      uColor: { value: new THREE.Color(color) },
      uOpacity: { value: opacity },
      uTime: { value: 0 },
    },
    vertexShader: /* glsl */`
      varying vec2 vUv;
      void main() { vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }
    `,
    fragmentShader: /* glsl */`
      uniform vec3 uColor;
      uniform float uOpacity;
      uniform float uTime;
      varying vec2 vUv;
      void main() {
        float dx = abs(vUv.x - 0.5) * 2.0;
        float core = exp(-dx * dx * 3.5);
        float rays = 0.78 + 0.22 * sin(vUv.x * 24.0 + uTime * 0.45) * cos(vUv.x * 12.0 - uTime * 0.22);
        float vert = smoothstep(0.0, 0.22, vUv.y) * smoothstep(1.0, 0.14, vUv.y);
        gl_FragColor = vec4(uColor, core * rays * vert * uOpacity);
      }
    `,
  });
  return new THREE.Mesh(geo, mat);
}

export function createBokehDust({
  count = 140,
  bounds = [18, 8, 22],
  colorA = 0xffe4ad,
  colorB = 0x7bc8ff,
  size = 0.16,
  opacity = 0.48,
  seed = 101,
} = {}) {
  const geo = new THREE.BufferGeometry();
  const pos = new Float32Array(count * 3);
  const phases = new Float32Array(count);
  const scales = new Float32Array(count);
  const colors = new Float32Array(count * 3);

  let s = seed;
  const rand = () => { s = (s * 1664525 + 1013904223) >>> 0; return s / 4294967296; };
  const cA = new THREE.Color(colorA);
  const cB = new THREE.Color(colorB);
  const tmp = new THREE.Color();

  for (let i = 0; i < count; i++) {
    pos[i * 3 + 0] = (rand() - 0.5) * bounds[0];
    pos[i * 3 + 1] = (rand() - 0.5) * bounds[1];
    pos[i * 3 + 2] = (rand() - 0.5) * bounds[2];
    phases[i] = rand() * Math.PI * 2;
    scales[i] = 0.4 + rand() * 1.3;
    tmp.copy(cA).lerp(cB, rand() * 0.5);
    colors[i * 3 + 0] = tmp.r;
    colors[i * 3 + 1] = tmp.g;
    colors[i * 3 + 2] = tmp.b;
  }

  geo.setAttribute('position', new THREE.BufferAttribute(pos, 3));
  geo.setAttribute('aPhase', new THREE.BufferAttribute(phases, 1));
  geo.setAttribute('aScale', new THREE.BufferAttribute(scales, 1));
  geo.setAttribute('aColor', new THREE.BufferAttribute(colors, 3));

  const mat = new THREE.ShaderMaterial({
    transparent: true,
    depthWrite: false,
    blending: THREE.AdditiveBlending,
    uniforms: {
      uTime: { value: 0 },
      uSize: { value: size * 460.0 },
      uOpacity: { value: opacity },
    },
    vertexShader: /* glsl */`
      attribute float aPhase;
      attribute float aScale;
      attribute vec3 aColor;
      uniform float uTime;
      uniform float uSize;
      varying vec3 vColor;
      varying float vAlpha;
      void main() {
        vColor = aColor;
        vec3 p = position;
        p.x += sin(uTime * 0.28 + aPhase) * 0.22;
        p.y += cos(uTime * 0.22 + aPhase * 1.3) * 0.16;
        vAlpha = 0.52 + 0.48 * sin(uTime * 0.75 + aPhase);
        vec4 mv = modelViewMatrix * vec4(p, 1.0);
        gl_PointSize = uSize * aScale / max(1.0, -mv.z);
        gl_Position = projectionMatrix * mv;
      }
    `,
    fragmentShader: /* glsl */`
      uniform float uOpacity;
      varying vec3 vColor;
      varying float vAlpha;
      void main() {
        float d = length(gl_PointCoord - 0.5) * 2.0;
        float soft = exp(-d * d * 3.2) * smoothstep(1.0, 0.2, d);
        gl_FragColor = vec4(vColor, soft * vAlpha * uOpacity);
      }
    `,
  });
  return new THREE.Points(geo, mat);
}

/**
 * 3D 发光能量管线着色器（用于学生成长轨迹 & 教育生态光带）
 */
export function createEnergyRibbonMaterial({ color = 0xffcf70, speed = 0.45, opacity = 0.92 } = {}) {
  return new THREE.ShaderMaterial({
    transparent: true,
    depthWrite: false,
    blending: THREE.AdditiveBlending,
    uniforms: {
      uColor: { value: new THREE.Color(color) },
      uTime: { value: 0 },
      uSpeed: { value: speed },
      uProgress: { value: 1.0 },
      uOpacity: { value: opacity },
    },
    vertexShader: /* glsl */`
      varying vec2 vUv;
      void main() { vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }
    `,
    fragmentShader: /* glsl */`
      uniform vec3 uColor;
      uniform float uTime;
      uniform float uSpeed;
      uniform float uProgress;
      uniform float uOpacity;
      varying vec2 vUv;
      void main() {
        if (vUv.x > uProgress) discard;
        float head = exp(-pow((vUv.x - uProgress) * 18.0, 2.0)) * 1.8;
        float pulse = 0.65 + 0.35 * sin((vUv.x - uTime * uSpeed) * 22.0);
        float fadeTail = smoothstep(0.0, 0.12, vUv.x);
        vec3 col = mix(uColor, vec3(1.0, 0.97, 0.88), clamp(head * 0.6, 0.0, 0.85));
        gl_FragColor = vec4(col, (pulse * 0.72 + head) * fadeTail * uOpacity);
      }
    `,
  });
}

export function createWaterShimmerPlane({ width = 18, height = 6 } = {}) {
  const geo = new THREE.PlaneGeometry(width, height, 1, 1);
  const mat = new THREE.ShaderMaterial({
    transparent: true,
    depthWrite: false,
    uniforms: {
      uTime: { value: 0 },
      uColorA: { value: new THREE.Color(0x52a8e8) },
      uColorB: { value: new THREE.Color(0xe0b566) },
    },
    vertexShader: /* glsl */`
      varying vec2 vUv;
      void main() { vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }
    `,
    fragmentShader: /* glsl */`
      uniform float uTime;
      uniform vec3 uColorA;
      uniform vec3 uColorB;
      varying vec2 vUv;
      void main() {
        vec2 p = vUv * vec2(12.0, 26.0);
        float w1 = sin(p.x * 1.1 + uTime * 0.9 + sin(p.y * 0.6)) * 0.5 + 0.5;
        float w2 = cos(p.x * 1.7 - uTime * 0.7 + p.y * 0.9) * 0.5 + 0.5;
        float shimmer = pow(w1 * w2, 2.2);
        float fadeX = smoothstep(0.0, 0.22, vUv.x) * smoothstep(1.0, 0.78, vUv.x);
        float fadeY = smoothstep(0.0, 0.3, vUv.y) * smoothstep(1.0, 0.15, vUv.y);
        vec3 col = mix(uColorA, uColorB, 0.35 + 0.4 * sin(vUv.x * 4.0 + uTime * 0.3));
        gl_FragColor = vec4(col, shimmer * fadeX * fadeY * 0.24);
      }
    `,
  });
  return new THREE.Mesh(geo, mat);
}
