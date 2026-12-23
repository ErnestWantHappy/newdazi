import * as THREE from 'three';

function createRoundedRectShape(w, h, r) {
  const shape = new THREE.Shape();
  const x = -w / 2;
  const y = -h / 2;
  shape.moveTo(x + r, y);
  shape.lineTo(x + w - r, y);
  shape.quadraticCurveTo(x + w, y, x + w, y + r);
  shape.lineTo(x + w, y + h - r);
  shape.quadraticCurveTo(x + w, y + h, x + w - r, y + h);
  shape.lineTo(x + r, y + h);
  shape.quadraticCurveTo(x, y + h, x, y + h - r);
  shape.lineTo(x, y + r);
  shape.quadraticCurveTo(x, y, x + r, y);
  return shape;
}

/**
 * 苹果工业设计级 3D 超薄拉丝金属玻璃悬浮显示屏
 */
export function createGlassDisplay({
  width = 4.6,
  height = 2.65,
  depth = 0.045,
  bezel = 0.065,
  metalColor = 0xc8d0da,
  screenTexture = null,
  emissiveIntensity = 0.92,
} = {}) {
  const group = new THREE.Group();

  // 1. 拉丝金属外框（倒角 Extrude）
  const frameShape = createRoundedRectShape(width + bezel * 2, height + bezel * 2, 0.11);
  const frameGeo = new THREE.ExtrudeGeometry(frameShape, {
    depth,
    bevelEnabled: true,
    bevelThickness: 0.012,
    bevelSize: 0.012,
    bevelSegments: 3,
  });
  frameGeo.center();

  const frameMat = new THREE.MeshStandardMaterial({
    color: metalColor,
    metalness: 0.86,
    roughness: 0.22,
  });
  const frameMesh = new THREE.Mesh(frameGeo, frameMat);
  frameMesh.castShadow = true;
  frameMesh.receiveShadow = true;
  group.add(frameMesh);

  // 2. 极窄黑色内衬边框
  const innerGeo = new THREE.PlaneGeometry(width + 0.04, height + 0.04);
  const innerMat = new THREE.MeshBasicMaterial({ color: 0x0a0e16 });
  const innerMesh = new THREE.Mesh(innerGeo, innerMat);
  innerMesh.position.z = depth * 0.5 + 0.013;
  group.add(innerMesh);

  // 3. 高清自发光屏幕面板（保持原始色彩锐利）
  const screenGeo = new THREE.PlaneGeometry(width, height);
  const screenMat = new THREE.MeshBasicMaterial({
    map: screenTexture,
    toneMapped: false,
    color: new THREE.Color().setScalar(emissiveIntensity),
  });
  const screenMesh = new THREE.Mesh(screenGeo, screenMat);
  screenMesh.position.z = depth * 0.5 + 0.015;
  group.add(screenMesh);

  // 4. 极克制的玻璃表面高光反光层（斜角扫光感）
  const glassGeo = new THREE.PlaneGeometry(width + 0.02, height + 0.02);
  const glassMat = new THREE.ShaderMaterial({
    transparent: true,
    depthWrite: false,
    blending: THREE.AdditiveBlending,
    uniforms: {
      uSheen: { value: 0.09 },
    },
    vertexShader: /* glsl */`
      varying vec2 vUv;
      void main() {
        vUv = uv;
        gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0);
      }
    `,
    fragmentShader: /* glsl */`
      uniform float uSheen;
      varying vec2 vUv;
      void main() {
        float diag = smoothstep(0.15, 0.85, vUv.x * 0.65 + vUv.y * 0.55);
        float streak = exp(-pow((vUv.x * 0.8 + vUv.y * 0.5 - 0.85) * 4.5, 2.0));
        float edge = smoothstep(0.95, 1.0, max(abs(vUv.x - 0.5), abs(vUv.y - 0.5)) * 2.0);
        float a = (diag * 0.35 + streak * 0.65) * uSheen + edge * 0.06;
        gl_FragColor = vec4(0.92, 0.97, 1.0, a);
      }
    `,
  });
  const glassMesh = new THREE.Mesh(glassGeo, glassMat);
  glassMesh.position.z = depth * 0.5 + 0.018;
  group.add(glassMesh);

  return { group, screenMesh, screenMat, frameMesh };
}

/**
 * 3D 悬浮磨砂玻璃信息卡片
 */
export function createFloatingGlassCard({ width = 1.65, height = 0.96, texture = null } = {}) {
  const group = new THREE.Group();

  const cardGeo = new THREE.PlaneGeometry(width, height);
  const cardMat = new THREE.MeshBasicMaterial({
    map: texture,
    transparent: true,
    toneMapped: false,
  });
  const cardMesh = new THREE.Mesh(cardGeo, cardMat);
  group.add(cardMesh);

  // 柔和外发光背影
  const glowGeo = new THREE.PlaneGeometry(width * 1.08, height * 1.12);
  const glowMat = new THREE.ShaderMaterial({
    transparent: true,
    depthWrite: false,
    uniforms: {},
    vertexShader: /* glsl */`
      varying vec2 vUv;
      void main() { vUv = uv; gl_Position = projectionMatrix * modelViewMatrix * vec4(position, 1.0); }
    `,
    fragmentShader: /* glsl */`
      varying vec2 vUv;
      void main() {
        vec2 d = abs(vUv - 0.5) * 2.0;
        float box = max(d.x, d.y);
        float a = smoothstep(1.0, 0.72, box) * 0.14;
        gl_FragColor = vec4(0.05, 0.10, 0.18, a);
      }
    `,
  });
  const glowMesh = new THREE.Mesh(glowGeo, glowMat);
  glowMesh.position.z = -0.03;
  group.add(glowMesh);

  return group;
}
