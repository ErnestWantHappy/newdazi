import * as THREE from 'three';
import { createCinemaEngine } from './core/cinemaEngine.js';
import { buildAct01 } from './acts/act01_dawn_portal.js';
import { buildAct02 } from './acts/act02_works_gallery.js';
import { buildAct03 } from './acts/act03_data_growth.js';
import { buildAct04 } from './acts/act04_research_wall.js';
import { buildAct05 } from './acts/act05_ecosystem_ascend.js';
import { buildAct06 } from './acts/act06_brand_finale.js';

function loadTex(loader, url) {
  return new Promise((resolve) => {
    loader.load(url, resolve, undefined, () => resolve(null));
  });
}

async function fetchJson(url) {
  const res = await fetch(url);
  return res.json();
}

async function init() {
  await document.fonts.ready;

  const params = new URLSearchParams(window.location.search);
  const onlyAct = params.get('act'); // 若指定则按需仅加载该幕资源，极大降低显存与初始化耗时

  const canvas = document.getElementById('webgl-stage');
  const hud = document.getElementById('hud-layer');
  const bars = document.getElementById('cinema-bars');

  const engine = createCinemaEngine(canvas);
  const loader = new THREE.TextureLoader();

  const need = (id) => !onlyAct || onlyAct === id;
  const manifest = (need('act01') || need('act02') || need('act04'))
    ? await fetchJson('/data/real_bundle/assets_manifest.json')
    : null;

  const acts = {};

  if (need('act01')) {
    const tbTex = await Promise.all((manifest.textbooks || []).map((u) => loadTex(loader, u)));
    acts.act01 = buildAct01({ textbookTextures: tbTex.filter(Boolean), maxAnisotropy: engine.maxAnisotropy });
  }
  if (need('act02')) {
    const [pyWorks, flowcharts, wTex] = await Promise.all([
      fetchJson('/data/real_bundle/real_python_works.json'),
      fetchJson('/data/real_bundle/real_flowcharts.json'),
      Promise.all((manifest.works || []).map((u) => loadTex(loader, u))),
    ]);
    acts.act02 = buildAct02({
      workTextures: wTex.filter(Boolean),
      pythonWork: pyWorks[0],
      flowchartData: flowcharts[0],
      maxAnisotropy: engine.maxAnisotropy,
    });
  }
  if (need('act03')) {
    const [metricsData, feedbackList] = await Promise.all([
      fetchJson('/data/real_bundle/real_metrics.json'),
      fetchJson('/data/real_bundle/real_feedback.json'),
    ]);
    acts.act03 = buildAct03({ metricsData, feedbackList, maxAnisotropy: engine.maxAnisotropy });
  }
  if (need('act04')) {
    const [researchTopics, rTex] = await Promise.all([
      fetchJson('/data/real_bundle/real_research_topics.json'),
      Promise.all((manifest.research_wall || []).map((u) => loadTex(loader, u))),
    ]);
    acts.act04 = buildAct04({
      researchTextures: rTex.filter(Boolean),
      researchTopics,
      maxAnisotropy: engine.maxAnisotropy,
    });
  }
  if (need('act05')) {
    acts.act05 = buildAct05();
  }
  if (need('act06')) {
    const logoTex = await loadTex(loader, '/assets/brand/logo.png');
    acts.act06 = buildAct06({ logoTexture: logoTex, maxAnisotropy: engine.maxAnisotropy });
  }

  Object.values(acts).forEach((a) => {
    a.root.visible = false;
    engine.scene.add(a.root);
  });

  let activeActId = null;

  window.CinemaV2 = {
    ready: true,
    setViewport(w, h) {
      engine.setViewportSize(w, h);
    },
    renderFrame(actId, localT = 0, globalT = 0, options = {}) {
      const target = acts[actId];
      if (!target) throw new Error(`Unknown or unloaded actId: ${actId}`);
      if (activeActId !== actId) {
        if (activeActId && acts[activeActId]) acts[activeActId].root.visible = false;
        target.root.visible = true;
        activeActId = actId;
      }
      if (options.cinemaBars) bars.classList.add('active');
      else bars.classList.remove('active');

      target.renderHUD(hud, localT);
      target.update(localT, engine.camera);
      engine.render(globalT, target.grade);
      return true;
    },
  };

  const firstId = onlyAct && acts[onlyAct] ? onlyAct : 'act01';
  window.CinemaV2.renderFrame(firstId, 3.0, 3.0, { cinemaBars: false });
}

init().catch((err) => {
  console.error('CinemaV2 init failed:', err);
  window.__CINEMA_V2_ERROR__ = String(err);
});
