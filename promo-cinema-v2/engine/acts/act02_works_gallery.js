import * as THREE from 'three';
import { createMirrorFloor } from '../core/mirrorFloor.js';
import { createSunbeamMesh, createBokehDust, createEnergyRibbonMaterial } from '../core/volumetrics.js';
import { createRealPythonPrismUI } from '../core/codeFlowFactory.js';
import { showMinimalCaption, clamp01, easeOutCubic, easeInOutCubic } from '../core/hudAnimator.js';

/**
 * 解析真实学生流程图 JSON，构建居中缩放规整、清晰大字号的真 3D 发光雕塑
 */
function build3DFlowchartSculpture(flowchartData) {
  const group = new THREE.Group();
  const nodes = flowchartData?.nodes || [];
  const edges = flowchartData?.edges || [];
  if (!nodes.length) return { group, ribbons: [] };

  let minX = Infinity, maxX = -Infinity, minY = Infinity, maxY = -Infinity;
  nodes.forEach((n) => {
    minX = Math.min(minX, n.x); maxX = Math.max(maxX, n.x);
    minY = Math.min(minY, n.y); maxY = Math.max(maxY, n.y);
  });
  const cx = (minX + maxX) * 0.5;
  const cy = (minY + maxY) * 0.5;
  const scale = 0.0068; // 精确缩放到 3.6m 高度内，完整落入镜头

  const posMap = new Map();
  const nodeMat = new THREE.MeshPhysicalMaterial({
    color: 0x267ce0,
    emissive: 0x0c3468,
    emissiveIntensity: 0.85,
    roughness: 0.18,
    metalness: 0.35,
    transparent: true,
    opacity: 0.90,
  });

  nodes.forEach((n, idx) => {
    const px = (n.x - cx) * scale;
    const py = -(n.y - cy) * scale;
    const pz = Math.sin(idx * 1.15) * 0.28;
    const v = new THREE.Vector3(px, py, pz);
    posMap.set(n.id, v);

    const geo = n.type === 'decision' || (n.text && n.text.includes('？'))
      ? new THREE.OctahedronGeometry(0.24, 0)
      : new THREE.BoxGeometry(0.95, 0.34, 0.14);
    const mesh = new THREE.Mesh(geo, nodeMat);
    mesh.position.copy(v);
    group.add(mesh);

    const edge = new THREE.LineSegments(
      new THREE.EdgesGeometry(geo),
      new THREE.LineBasicMaterial({ color: 0x8be2ff, transparent: true, opacity: 0.90 })
    );
    edge.position.copy(v);
    group.add(edge);

    const lc = document.createElement('canvas');
    lc.width = 512; lc.height = 128;
    const lctx = lc.getContext('2d');
    lctx.fillStyle = '#FFFFFF';
    lctx.font = '600 40px PromoSans, "Microsoft YaHei", sans-serif';
    const txt = (n.text || '步骤').slice(0, 10);
    lctx.fillText(txt, (512 - lctx.measureText(txt).width) * 0.5, 78);
    const spTex = new THREE.CanvasTexture(lc);
    spTex.colorSpace = THREE.SRGBColorSpace;
    const sp = new THREE.Mesh(
      new THREE.PlaneGeometry(1.18, 0.29),
      new THREE.MeshBasicMaterial({ map: spTex, transparent: true, toneMapped: false })
    );
    sp.position.set(v.x, v.y, v.z + 0.11);
    group.add(sp);
  });

  const ribbons = [];
  edges.forEach((e, idx) => {
    const a = posMap.get(e.sourceNodeId);
    const b = posMap.get(e.targetNodeId);
    if (!a || !b) return;
    const mid = a.clone().add(b).multiplyScalar(0.5);
    mid.z += (idx % 2 === 0 ? 0.32 : -0.22);
    const curve = new THREE.QuadraticBezierCurve3(a, mid, b);
    const tubeGeo = new THREE.TubeGeometry(curve, 24, 0.022, 8, false);
    const mat = createEnergyRibbonMaterial({
      color: idx % 2 === 0 ? 0x4ae2be : 0x52b6ff,
      speed: 0.65,
      opacity: 0.95,
    });
    group.add(new THREE.Mesh(tubeGeo, mat));
    ribbons.push(mat);
  });

  return { group, ribbons };
}

export function buildAct02({ workTextures, pythonWork, flowchartData, maxAnisotropy }) {
  const root = new THREE.Group();
  root.add(createMirrorFloor({ width: 80, depth: 180, y: -1.65, texSize: 1024, tintOpacity: 0.65 }));

  const key = new THREE.DirectionalLight(0xeef6ff, 1.45);
  key.position.set(-4, 10, 6);
  root.add(key);
  const rim = new THREE.DirectionalLight(0x88c8ff, 1.1);
  rim.position.set(6, 8, -40);
  root.add(rim);
  root.add(new THREE.AmbientLight(0x526b8c, 0.85));

  // 1. 段一（z = 3 到 -38）：32 座真实学生作品分布在走廊两翼，物理受光绝不爆白！
  const slabGeo = new THREE.PlaneGeometry(2.55, 1.70);
  const backGeo = new THREE.BoxGeometry(2.64, 1.78, 0.04);
  const backMat = new THREE.MeshStandardMaterial({ color: 0x1c2536, metalness: 0.82, roughness: 0.28 });
  const frameGeo = new THREE.EdgesGeometry(new THREE.BoxGeometry(2.66, 1.80, 0.05));
  const frameMat = new THREE.LineBasicMaterial({ color: 0xd4b278, transparent: true, opacity: 0.45 });

  const slabs = [];
  for (let i = 0; i < 32; i++) {
    const tex = workTextures[i % Math.max(1, workTextures.length)];
    if (tex) {
      tex.colorSpace = THREE.SRGBColorSpace;
      tex.anisotropy = maxAnisotropy;
    }
    const g = new THREE.Group();
    const back = new THREE.Mesh(backGeo, backMat);
    back.position.z = -0.025;
    g.add(back);
    // 柔和控光自发光基底（0xb8c4d4 既能清晰展示真实学生作品细节，又彻底杜绝 Bloom 过曝）
    const mat = new THREE.MeshBasicMaterial({
      map: tex || null,
      color: 0xb8c4d4,
      toneMapped: true,
    });
    g.add(new THREE.Mesh(slabGeo, mat));
    g.add(new THREE.LineSegments(frameGeo, frameMat));

    const side = i % 2 === 0 ? -1 : 1;
    const zPos = 2.0 - i * 1.45;
    const xPos = side * (2.65 + (i % 3) * 0.75);
    const yPos = 0.05 + ((i % 4) - 1.5) * 0.46;
    g.position.set(xPos, yPos, zPos);
    g.rotation.y = -side * (0.34 + (i % 3) * 0.08);
    root.add(g);
    slabs.push({ g, baseY: yPos, phase: i * 0.5 });
  }

  // 2. 段二（独立纯净暗调展厅 z = -62，后方无任何白色作品板遮挡！）
  const pyUI = createRealPythonPrismUI(pythonWork, maxAnisotropy);
  const prismGroup = new THREE.Group();
  const prismMesh = new THREE.Mesh(
    new THREE.PlaneGeometry(4.6, 2.7),
    new THREE.MeshBasicMaterial({ map: pyUI.texture, transparent: true, toneMapped: false })
  );
  prismGroup.add(prismMesh);
  prismGroup.position.set(0.0, 0.35, -62.0);
  root.add(prismGroup);

  // 3. 段三（独立纯净暗调展厅 z = -88，完整居中展示真 3D 流程图雕塑！）
  const fcBuilt = build3DFlowchartSculpture(flowchartData);
  fcBuilt.group.position.set(0.0, 0.35, -88.0);
  root.add(fcBuilt.group);

  const beams = [];
  for (let i = 0; i < 6; i++) {
    const b = createSunbeamMesh({ width: 3.6, height: 10.5, color: 0x9cd2ff, opacity: 0.13 });
    b.position.set((i % 2 === 0 ? -3.0 : 3.0), 3.6, -6 - i * 14);
    b.rotation.z = i % 2 === 0 ? -0.18 : 0.18;
    root.add(b);
    beams.push(b);
  }

  const dust = createBokehDust({
    count: 240,
    bounds: [14, 7, 98],
    colorA: 0x76c4ff,
    colorB: 0xffe0a0,
    size: 0.15,
    opacity: 0.42,
    seed: 2002,
  });
  dust.position.set(0, 0.6, -45);
  root.add(dust);

  return {
    root,
    duration: 22.6,
    grade: { vignette: 0.34, warmth: 0.025, grain: 0.014, bloomStrength: 0.22, bloomThreshold: 0.92, exposure: 1.02 },
    update(localT, camera) {
      slabs.forEach((s) => {
        s.g.position.y = s.baseY + Math.sin(localT * 0.7 + s.phase) * 0.04;
      });
      beams.forEach((b, i) => { b.material.uniforms.uTime.value = localT + i; });
      dust.material.uniforms.uTime.value = localT;

      if (localT < 8.0) {
        // 高速穿行真实学生作品长廊（z = 4.5 -> -38）
        const p = easeInOutCubic(localT / 8.0);
        const z = 4.5 - p * 42.5;
        const x = Math.sin(p * Math.PI * 2.5) * 0.85;
        const y = 0.25 + Math.cos(p * Math.PI * 2.0) * 0.20;
        camera.position.set(x, y, z);
        camera.lookAt(x * 0.25, 0.15, z - 8.0);
        camera.rotation.z = Math.sin(p * Math.PI * 2.5) * -0.05;
      } else if (localT < 15.2) {
        // 驶入 z=-62 纯净暗厅，环绕真实 Python 代码棱镜并逐行运行
        pyUI.update(localT, 7.8);
        const p = easeInOutCubic((localT - 8.0) / 7.2);
        const ang = -0.18 + p * 0.36;
        camera.position.set(Math.sin(ang) * 5.6, 0.32 + Math.sin(p * Math.PI) * 0.12, -62.0 + Math.cos(ang) * 5.6);
        camera.lookAt(0.0, 0.32, -62.0);
        camera.rotation.z = 0;
      } else {
        // 驶入 z=-88 纯净暗厅，绕飞完整居中真 3D 流程图雕塑
        const p = easeInOutCubic((localT - 15.2) / 7.4);
        const ang = -0.45 + p * 0.90;
        const dist = 5.4 - p * 0.5;
        camera.position.set(Math.sin(ang) * dist, 0.42 + p * 0.28, -88.0 + Math.cos(ang) * dist);
        camera.lookAt(0.0, 0.35, -88.0);
        fcBuilt.ribbons.forEach((r) => {
          r.uniforms.uTime.value = localT;
          r.uniforms.uProgress.value = easeOutCubic((localT - 15.0) / 2.2);
        });
      }
    },
    renderHUD(hud, localT) {
      if (localT >= 0.8 && localT <= 5.4) {
        showMinimalCaption(hud, localT, 0.8, 5.4, '八万六千份真实作品，在这里被温柔点亮', '86,365 份真实学生实践作品');
      } else if (localT >= 8.6 && localT <= 14.2) {
        showMinimalCaption(hud, localT, 8.6, 14.2, '每一行奔跑的代码，都是少年与世界的对话', '18,570 次真实 Python 代码提交与判题');
      } else if (localT >= 15.8 && localT <= 21.5) {
        showMinimalCaption(hud, localT, 15.8, 21.5, '每一步推演，都让思考拥有了清晰的形状', '9,576 份真实逻辑流程图');
      } else {
        hud.innerHTML = '';
      }
    },
  };
}
