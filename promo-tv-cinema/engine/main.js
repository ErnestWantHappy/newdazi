import * as THREE from 'three';
import { createCinemaEngine } from './core/cinemaEngine.js';
import {
  createPlatformAwakenUI,
  createTextbookLiveUI,
  createClassroomTypingLiveUI,
  createPythonLiveUI,
  createFlowchartLiveUI,
  createGradingLiveUI,
  createAnalyticsLiveUI,
} from './core/uiCanvasFactory.js';
import { buildShot01 } from './scenes/shot01_morning_desk.js';
import { buildShot02 } from './scenes/shot02_screen_awaken.js';
import { buildShot03 } from './scenes/shot03_textbook_companion.js';
import { buildShot04 } from './scenes/shot04_classroom_typing.js';
import { buildShot05 } from './scenes/shot05_code_flowchart.js';
import { buildShot06 } from './scenes/shot06_ai_grading.js';
import { buildShot07 } from './scenes/shot07_analytics_growth.js';
import { buildShot08 } from './scenes/shot08_xiangshan_constellation.js';
import { buildShot09 } from './scenes/shot09_brand_finale.js';

function loadTex(loader, url) {
  return new Promise((resolve, reject) => {
    loader.load(url, resolve, undefined, reject);
  });
}

function loadImg(url) {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.onload = () => resolve(img);
    img.onerror = reject;
    img.src = url;
  });
}

async function init() {
  await document.fonts.ready;

  const canvas = document.getElementById('webgl-stage');
  const hud = document.getElementById('hud-layer');
  const bars = document.getElementById('cinema-bars');

  const engine = createCinemaEngine(canvas);
  const texLoader = new THREE.TextureLoader();

  const [
    plate01, plate03, plate05, plate06, plate08, logoTex,
    logoImg, uiBooksImg, uiOverviewImg, uiExamImg, uiResearchImg,
  ] = await Promise.all([
    loadTex(texLoader, '/assets/plates/plate_01_morning_desk.png'),
    loadTex(texLoader, '/assets/plates/plate_03_warm_studio.png'),
    loadTex(texLoader, '/assets/plates/plate_05_dark_atelier.png'),
    loadTex(texLoader, '/assets/plates/plate_06_warm_grading.png'),
    loadTex(texLoader, '/assets/plates/plate_08_xiangshan_coast.png'),
    loadTex(texLoader, '/assets/brand/logo.png'),
    loadImg('/assets/brand/logo.png').catch(() => null),
    loadImg('/assets/ui/ui_books.png').catch(() => null),
    loadImg('/assets/ui/ui_overview.png').catch(() => null),
    loadImg('/assets/ui/ui_exam.png').catch(() => null),
    loadImg('/assets/ui/ui_research.png').catch(() => null),
  ]);

  const awakenUI = createPlatformAwakenUI({ uiOverviewImg, logoImg, anisotropy: engine.maxAnisotropy });
  const textbookUI = createTextbookLiveUI({ uiBooksImg, anisotropy: engine.maxAnisotropy });
  const classroomUI = createClassroomTypingLiveUI({ anisotropy: engine.maxAnisotropy });
  const pythonUI = createPythonLiveUI({ anisotropy: engine.maxAnisotropy });
  const flowchartUI = createFlowchartLiveUI({ anisotropy: engine.maxAnisotropy });
  const gradingUI = createGradingLiveUI({ anisotropy: engine.maxAnisotropy });
  const analyticsUI = createAnalyticsLiveUI({ anisotropy: engine.maxAnisotropy });

  const shots = {
    shot01: buildShot01({ plateTexture: plate01, maxAnisotropy: engine.maxAnisotropy }),
    shot02: buildShot02({ plateTexture: plate05, awakenUI, maxAnisotropy: engine.maxAnisotropy }),
    shot03: buildShot03({ plateTexture: plate03, textbookUI, maxAnisotropy: engine.maxAnisotropy }),
    shot04: buildShot04({ plateTexture: plate03, classroomUI, maxAnisotropy: engine.maxAnisotropy }),
    shot05: buildShot05({ plateTexture: plate05, pythonUI, flowchartUI, maxAnisotropy: engine.maxAnisotropy }),
    shot06: buildShot06({ plateTexture: plate06, gradingUI, maxAnisotropy: engine.maxAnisotropy }),
    shot07: buildShot07({ plateTexture: plate05, analyticsUI, maxAnisotropy: engine.maxAnisotropy }),
    shot08: buildShot08({ plateTexture: plate08, uiOverviewImg, uiExamImg, uiResearchImg, maxAnisotropy: engine.maxAnisotropy }),
    shot09: buildShot09({ logoTexture: logoTex, maxAnisotropy: engine.maxAnisotropy }),
  };

  Object.values(shots).forEach((s) => {
    s.root.visible = false;
    engine.scene.add(s.root);
  });

  let activeShotId = null;

  window.CinemaStage = {
    ready: true,
    renderFrame(shotId, localT = 3.0, globalT = 3.0, options = {}) {
      const target = shots[shotId];
      if (!target) throw new Error(`Unknown shotId: ${shotId}`);

      if (activeShotId !== shotId) {
        if (activeShotId && shots[activeShotId]) shots[activeShotId].root.visible = false;
        target.root.visible = true;
        activeShotId = shotId;
      }

      if (options.cinemaBars) bars.classList.add('active');
      else bars.classList.remove('active');

      target.renderHUD(hud, localT);
      target.update(localT, engine.camera);
      engine.render(globalT, target.grade);
      return true;
    },
  };

  window.CinemaStage.renderFrame('shot01', 3.2, 3.2, { cinemaBars: false });
}

init().catch((err) => {
  console.error('CinemaStage init failed:', err);
  window.__CINEMA_ERROR__ = String(err);
});
