import * as THREE from 'three';
import { EffectComposer } from 'three/addons/postprocessing/EffectComposer.js';
import { RenderPass } from 'three/addons/postprocessing/RenderPass.js';
import { UnrealBloomPass } from 'three/addons/postprocessing/UnrealBloomPass.js';
import { ShaderPass } from 'three/addons/postprocessing/ShaderPass.js';
import { OutputPass } from 'three/addons/postprocessing/OutputPass.js';
import { RoomEnvironment } from 'three/addons/environments/RoomEnvironment.js';

const CinemaFilmShader = {
  uniforms: {
    tDiffuse: { value: null },
    uTime: { value: 0 },
    uRes: { value: new THREE.Vector2(1920, 1080) },
    uVignette: { value: 0.34 },
    uGrain: { value: 0.015 },
    uChromatic: { value: 0.00065 },
    uWarmth: { value: 0.045 },
    uContrast: { value: 1.055 },
  },
  vertexShader: /* glsl */`
    varying vec2 vUv;
    void main() { vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }
  `,
  fragmentShader: /* glsl */`
    uniform sampler2D tDiffuse;
    uniform float uTime;
    uniform vec2 uRes;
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
      vec2 dir = center * uChromatic * smoothstep(0.22, 0.78, dist);
      float r = texture2D(tDiffuse, vUv + dir).r;
      float g = texture2D(tDiffuse, vUv).g;
      float b = texture2D(tDiffuse, vUv - dir).b;
      vec3 col = vec3(r, g, b);

      float luma = dot(col, vec3(0.2126, 0.7152, 0.0722));
      vec3 shadowTint = vec3(-0.010, 0.005, 0.022) * (1.0 - smoothstep(0.0, 0.45, luma));
      vec3 highTint = vec3(uWarmth, uWarmth * 0.55, -uWarmth * 0.32) * smoothstep(0.45, 0.95, luma);
      col += shadowTint + highTint;

      col = clamp((col - 0.5) * uContrast + 0.5, 0.0, 1.0);
      float vig = 1.0 - smoothstep(0.32, 0.94, dist) * uVignette;
      col *= vig;

      float n = (hash12(vUv * uRes + fract(uTime * 19.37)) - 0.5) * uGrain;
      col = clamp(col + n, 0.0, 1.0);
      gl_FragColor = vec4(col, 1.0);
    }
  `,
};

export function createCinemaEngine(canvas) {
  let width = window.innerWidth || 1920;
  let height = window.innerHeight || 1080;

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
  renderer.toneMappingExposure = 1.05;

  const pmrem = new THREE.PMREMGenerator(renderer);
  const scene = new THREE.Scene();
  scene.environment = pmrem.fromScene(new RoomEnvironment(), 0.04).texture;

  const camera = new THREE.PerspectiveCamera(42, width / height, 0.1, 220);

  let composer = null;
  let bloomPass = null;
  let gradePass = null;

  function buildComposer(w, h) {
    if (composer) composer.dispose();
    const rt = new THREE.WebGLRenderTarget(w, h, {
      samples: 4,
      type: THREE.HalfFloatType,
    });
    composer = new EffectComposer(renderer, rt);
    composer.addPass(new RenderPass(scene, camera));
    bloomPass = new UnrealBloomPass(new THREE.Vector2(w, h), 0.22, 0.50, 0.88);
    composer.addPass(bloomPass);
    gradePass = new ShaderPass(CinemaFilmShader);
    gradePass.uniforms.uRes.value.set(w, h);
    composer.addPass(gradePass);
    composer.addPass(new OutputPass());
  }

  buildComposer(width, height);

  return {
    renderer,
    scene,
    camera,
    maxAnisotropy: Math.min(16, renderer.capabilities.getMaxAnisotropy()),
    setViewportSize(w, h) {
      if (w === width && h === height) return;
      width = w;
      height = h;
      renderer.setSize(w, h, false);
      camera.aspect = w / h;
      camera.updateProjectionMatrix();
      buildComposer(w, h);
    },
    render(globalT, opts = {}) {
      gradePass.uniforms.uTime.value = globalT;
      if (opts.vignette !== undefined) gradePass.uniforms.uVignette.value = opts.vignette;
      if (opts.warmth !== undefined) gradePass.uniforms.uWarmth.value = opts.warmth;
      if (opts.grain !== undefined) gradePass.uniforms.uGrain.value = opts.grain;
      if (opts.bloomStrength !== undefined) bloomPass.strength = opts.bloomStrength;
      if (opts.bloomThreshold !== undefined) bloomPass.threshold = opts.bloomThreshold;
      if (opts.exposure !== undefined) renderer.toneMappingExposure = opts.exposure;
      composer.render();
    },
  };
}
