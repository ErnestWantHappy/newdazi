import * as THREE from 'three';
import { EffectComposer } from 'three/addons/postprocessing/EffectComposer.js';
import { RenderPass } from 'three/addons/postprocessing/RenderPass.js';
import { UnrealBloomPass } from 'three/addons/postprocessing/UnrealBloomPass.js';
import { ShaderPass } from 'three/addons/postprocessing/ShaderPass.js';
import { OutputPass } from 'three/addons/postprocessing/OutputPass.js';
import { RoomEnvironment } from 'three/addons/environments/RoomEnvironment.js';

const CinemaGradeShader = {
  uniforms: {
    tDiffuse: { value: null },
    uTime: { value: 0 },
    uVignette: { value: 0.34 },
    uGrain: { value: 0.016 },
    uChromatic: { value: 0.00075 },
    uWarmth: { value: 0.05 },
    uContrast: { value: 1.045 },
  },
  vertexShader: /* glsl */`
    varying vec2 vUv;
    void main() {
      vUv = uv;
      gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
    }
  `,
  fragmentShader: /* glsl */`
    uniform sampler2D tDiffuse;
    uniform float uTime;
    uniform float uVignette;
    uniform float uGrain;
    uniform float uChromatic;
    uniform float uWarmth;
    uniform float uContrast;
    varying vec2 vUv;

    float hash12(vec2 p) {
      vec3 p3 = fract(vec3(p.xyx) * 0.1031);
      p3 += dot(p3, p3.yzx + 33.33);
      return fract((p3.x + p3.y) * p3.z);
    }

    void main() {
      vec2 center = vUv - 0.5;
      float dist = length(center);

      // 极克制镜头边缘色散（保留中心画面文字绝对锐利）
      vec2 dir = center * uChromatic * smoothstep(0.18, 0.72, dist);
      float r = texture2D(tDiffuse, vUv + dir).r;
      float g = texture2D(tDiffuse, vUv).g;
      float b = texture2D(tDiffuse, vUv - dir).b;
      vec3 col = vec3(r, g, b);

      // 暖金高光微调 + 阴影极微青蓝分离（电影胶片曲线）
      float luma = dot(col, vec3(0.2126, 0.7152, 0.0722));
      vec3 shadowTint = vec3(-0.012, 0.004, 0.022) * (1.0 - smoothstep(0.0, 0.45, luma));
      vec3 highTint = vec3(uWarmth, uWarmth * 0.55, -uWarmth * 0.35) * smoothstep(0.45, 0.95, luma);
      col += shadowTint + highTint;

      // 柔滑对比度
      col = clamp((col - 0.5) * uContrast + 0.5, 0.0, 1.0);

      // 电影自然暗角
      float vig = 1.0 - smoothstep(0.32, 0.92, dist) * uVignette;
      col *= vig;

      // 极细 35mm 胶片颗粒
      float n = (hash12(vUv * vec2(1920.0, 1080.0) + fract(uTime * 17.31)) - 0.5) * uGrain;
      col = clamp(col + n, 0.0, 1.0);

      gl_FragColor = vec4(col, 1.0);
    }
  `,
};

export function createCinemaEngine(canvas) {
  const width = 1920;
  const height = 1080;

  const renderer = new THREE.WebGLRenderer({
    canvas,
    antialias: true,
    powerPreference: 'high-performance',
    preserveDrawingBuffer: true,
  });
  renderer.setSize(width, height, false);
  renderer.setPixelRatio(1);
  renderer.outputColorSpace = THREE.SRGBColorSpace;
  renderer.toneMapping = THREE.ACESFilmicToneMapping;
  renderer.toneMappingExposure = 1.04;
  renderer.shadowMap.enabled = true;
  renderer.shadowMap.type = THREE.PCFSoftShadowMap;

  const pmrem = new THREE.PMREMGenerator(renderer);
  const envTex = pmrem.fromScene(new RoomEnvironment(), 0.04).texture;

  const scene = new THREE.Scene();
  scene.environment = envTex;

  const camera = new THREE.PerspectiveCamera(36, width / height, 0.1, 100);
  camera.position.set(0, 0, 8);

  const renderTarget = new THREE.WebGLRenderTarget(width, height, {
    samples: 4,
    type: THREE.HalfFloatType,
  });
  const composer = new EffectComposer(renderer, renderTarget);
  const renderPass = new RenderPass(scene, camera);
  composer.addPass(renderPass);

  // 精细阈值辉光：只柔化高光，不糊文字
  const bloomPass = new UnrealBloomPass(new THREE.Vector2(width, height), 0.22, 0.55, 0.88);
  composer.addPass(bloomPass);

  const gradePass = new ShaderPass(CinemaGradeShader);
  composer.addPass(gradePass);

  const outputPass = new OutputPass();
  composer.addPass(outputPass);

  return {
    renderer,
    scene,
    camera,
    composer,
    bloomPass,
    gradePass,
    maxAnisotropy: Math.min(16, renderer.capabilities.getMaxAnisotropy()),
    render(globalT, opts = {}) {
      gradePass.uniforms.uTime.value = globalT;
      if (opts.vignette !== undefined) gradePass.uniforms.uVignette.value = opts.vignette;
      if (opts.warmth !== undefined) gradePass.uniforms.uWarmth.value = opts.warmth;
      if (opts.grain !== undefined) gradePass.uniforms.uGrain.value = opts.grain;
      if (opts.bloomStrength !== undefined) bloomPass.strength = opts.bloomStrength;
      if (opts.exposure !== undefined) renderer.toneMappingExposure = opts.exposure;
      composer.render();
    },
  };
}
