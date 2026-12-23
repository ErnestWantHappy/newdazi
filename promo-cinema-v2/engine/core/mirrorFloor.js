import * as THREE from 'three';
import { Reflector } from 'three/addons/objects/Reflector.js';

/**
 * 真实镜面黑曜石建筑地板（Reflector 实时倒影 + 径向雾化淡出黑曜石玻璃面层）
 */
export function createMirrorFloor({
  width = 110,
  depth = 140,
  y = -1.65,
  texSize = 1024,
  reflectColor = 0x556070,
  tintOpacity = 0.68,
} = {}) {
  const group = new THREE.Group();

  const geo = new THREE.PlaneGeometry(width, depth);
  const reflector = new Reflector(geo, {
    clipBias: 0.003,
    textureWidth: texSize,
    textureHeight: texSize,
    color: reflectColor,
  });
  reflector.rotation.x = -Math.PI / 2;
  reflector.position.y = y;
  group.add(reflector);

  // 覆在镜面上的微光黑曜石径向渐变阻尼层（让远端倒影自然融入深空，绝不生硬切边）
  const overlayMat = new THREE.ShaderMaterial({
    transparent: true,
    depthWrite: false,
    uniforms: {
      uBaseColor: { value: new THREE.Color(0x04070e) },
      uBaseAlpha: { value: tintOpacity },
    },
    vertexShader: /* glsl */`
      varying vec2 vUv;
      void main() { vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }
    `,
    fragmentShader: /* glsl */`
      uniform vec3 uBaseColor;
      uniform float uBaseAlpha;
      varying vec2 vUv;
      void main() {
        float d = length(vUv - 0.5) * 2.0;
        float a = mix(uBaseAlpha * 0.72, 0.99, smoothstep(0.25, 0.96, d));
        gl_FragColor = vec4(uBaseColor, a);
      }
    `,
  });
  const overlay = new THREE.Mesh(geo, overlayMat);
  overlay.rotation.x = -Math.PI / 2;
  overlay.position.y = y + 0.004;
  group.add(overlay);

  return group;
}
