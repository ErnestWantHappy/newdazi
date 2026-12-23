import * as THREE from 'three';
import { createMirrorFloor } from '../core/mirrorFloor.js';
import { createBokehDust, createEnergyRibbonMaterial } from '../core/volumetrics.js';
import { createFeedbackHoloTexture } from '../core/codeFlowFactory.js';
import { showMinimalCaption, clamp01, easeOutCubic, easeInOutCubic } from '../core/hudAnimator.js';

export function buildAct03({ metricsData, feedbackList, maxAnisotropy }) {
  const root = new THREE.Group();
  root.add(createMirrorFloor({ width: 100, depth: 110, y: -1.65, texSize: 1024, tintOpacity: 0.68 }));

  const key = new THREE.DirectionalLight(0xffd89c, 2.0);
  key.position.set(8, 12, 6);
  root.add(key);
  const fill = new THREE.DirectionalLight(0x5ab4ff, 1.4);
  fill.position.set(-10, 6, -10);
  root.add(fill);
  root.add(new THREE.AmbientLight(0x284066, 0.65));

  // 1. 基于 130 真实 158 天学习时序数据，构建 3,160 根磨砂晶柱 3D 地形山脉
  const daily = metricsData?.daily_series || [];
  const cols = Math.max(60, Math.min(158, daily.length || 120));
  const rows = 20;
  const count = cols * rows;
  const maxDay = Math.max(1, ...daily.map((d) => d.count));

  const barGeo = new THREE.BoxGeometry(0.16, 1.0, 0.16);
  barGeo.translate(0, 0.5, 0);
  const barMat = new THREE.MeshPhysicalMaterial({
    color: 0xffffff,
    roughness: 0.25,
    metalness: 0.45,
    transparent: true,
    opacity: 0.90,
  });
  const inst = new THREE.InstancedMesh(barGeo, barMat, count);
  const dummy = new THREE.Object3D();
  const cLow = new THREE.Color(0x1f62b8);
  const cMid = new THREE.Color(0x2ec4b6);
  const cHigh = new THREE.Color(0xffcc66);
  const tmpCol = new THREE.Color();

  const barMeta = [];
  for (let c = 0; c < cols; c++) {
    const rawVal = daily[c % Math.max(1, daily.length)]?.count || 200;
    const norm = Math.pow(rawVal / maxDay, 0.58);
    for (let r = 0; r < rows; r++) {
      const idx = c * rows + r;
      const x = (c - cols * 0.5) * 0.34;
      const z = (r - rows * 0.5) * 0.46 - 4.0;
      const rowEnv = Math.exp(-Math.pow((r - rows * 0.5) / 6.5, 2));
      const targetH = Math.max(0.14, (0.35 + norm * 3.85) * rowEnv);
      barMeta.push({ x, z, targetH, delay: (c / cols) * 4.5 + Math.abs(r - rows * 0.5) * 0.08 });

      tmpCol.copy(cLow).lerp(cMid, clamp01(norm * 1.4));
      if (norm > 0.45) tmpCol.lerp(cHigh, clamp01((norm - 0.45) * 1.8));
      inst.setColorAt(idx, tmpCol);
    }
  }
  inst.instanceColor.needsUpdate = true;
  root.add(inst);

  // 2. 12 条源自真实学生匿名打字/学习成长轨迹的 3D 暖金流光光带
  const trajs = metricsData?.trajectories || [[50, 60, 72, 84]];
  const ribbons = [];
  for (let i = 0; i < 12; i++) {
    const arr = trajs[i % trajs.length];
    const pts = [];
    for (let k = 0; k < arr.length; k++) {
      const p = k / Math.max(1, arr.length - 1);
      const val = (arr[k] - 20) / 100;
      pts.push(new THREE.Vector3(-14 + p * 28, -0.6 + val * 3.2 + i * 0.14, -7.5 + (i - 6) * 0.72 + Math.sin(p * 4.0 + i) * 0.6));
    }
    const curve = new THREE.CatmullRomCurve3(pts);
    const tubeGeo = new THREE.TubeGeometry(curve, 64, 0.036, 8, false);
    const mat = createEnergyRibbonMaterial({
      color: i % 3 === 0 ? 0xffd26a : 0x56c8ff,
      speed: 0.38,
      opacity: 0.92,
    });
    root.add(new THREE.Mesh(tubeGeo, mat));
    ribbons.push({ mat, delay: 2.2 + i * 0.25 });
  }

  // 3. 沿成长轨迹轻盈悬浮的 3 处真实脱敏教师反馈全息微刻（无边框卡片感）
  const fbSnippets = [
    [feedbackList?.[0] || '逻辑清晰，步骤完整', '真实批改维度 · 94,286 次细致评价'],
    [feedbackList?.[1] || '结构合理，善于优化', 'AI 辅助建议 · 1,293 次教师确认'],
    ['每一次认真作答，都值得被看见', '485,006 次物联网与实践响应'],
  ];
  const holos = fbSnippets.map(([txt, sub], idx) => {
    const m = new THREE.Mesh(
      new THREE.PlaneGeometry(4.6, 1.15),
      new THREE.MeshBasicMaterial({
        map: createFeedbackHoloTexture(txt, sub, maxAnisotropy),
        transparent: true,
        depthWrite: false,
        toneMapped: false,
      })
    );
    m.position.set(-4.2 + idx * 4.8, 2.85 + (idx % 2) * 0.42, -3.2 - idx * 1.2);
    m.rotation.y = 0.14 - idx * 0.12;
    root.add(m);
    return m;
  });

  const dust = createBokehDust({
    count: 200,
    bounds: [32, 9, 18],
    colorA: 0xffd67c,
    colorB: 0x5cc4ff,
    size: 0.15,
    opacity: 0.45,
    seed: 3003,
  });
  dust.position.set(0, 1.2, -4);
  root.add(dust);

  const camCurve = new THREE.CatmullRomCurve3([
    new THREE.Vector3(-13.5, 1.2, 7.5),
    new THREE.Vector3(-6.0, 2.3, 5.2),
    new THREE.Vector3(2.0, 2.8, 4.4),
    new THREE.Vector3(10.5, 2.2, 2.2),
    new THREE.Vector3(14.0, 3.2, -1.5),
  ]);

  return {
    root,
    duration: 20.6,
    grade: { vignette: 0.34, warmth: 0.04, grain: 0.014, bloomStrength: 0.24, exposure: 1.03 },
    update(localT, camera) {
      for (let i = 0; i < count; i++) {
        const bm = barMeta[i];
        const grow = easeOutCubic((localT - bm.delay * 0.7) / 1.8);
        dummy.position.set(bm.x, -1.65, bm.z);
        dummy.scale.set(1, Math.max(0.02, bm.targetH * grow), 1);
        dummy.updateMatrix();
        inst.setMatrixAt(i, dummy.matrix);
      }
      inst.instanceMatrix.needsUpdate = true;

      ribbons.forEach((r) => {
        r.mat.uniforms.uTime.value = localT;
        r.mat.uniforms.uProgress.value = easeOutCubic((localT - r.delay) / 4.2);
      });
      holos.forEach((h, idx) => {
        h.material.opacity = easeOutCubic((localT - (7.5 + idx * 1.8)) / 1.1);
        h.position.y = 2.85 + (idx % 2) * 0.42 + Math.sin(localT * 0.8 + idx) * 0.06;
      });
      dust.material.uniforms.uTime.value = localT;

      const cp = easeInOutCubic(localT / 20.4);
      camera.position.copy(camCurve.getPoint(cp));
      camera.lookAt(-1.5 + cp * 5.0, 0.5, -4.5);
    },
    renderHUD(hud, localT) {
      if (localT >= 1.2 && localT <= 7.8) {
        showMinimalCaption(hud, localT, 1.2, 7.8, '九十万次作答与练习，汇聚成看得见的成长脉络', '908,085 次真实学习记录 · 28,837 名学生');
      } else if (localT >= 10.2 && localT <= 16.8) {
        showMinimalCaption(hud, localT, 10.2, 16.8, '数字之外，是每一次被认真回应的努力', '94,286 次细致批改 · 1,293 次教师采用确认');
      } else {
        hud.innerHTML = '';
      }
    },
  };
}
