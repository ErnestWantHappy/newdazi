import fs from 'node:fs';
import http from 'node:http';
import path from 'node:path';
import { spawn } from 'node:child_process';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const PROMO_DIR = path.resolve(__dirname, '..');
const ROOT_DIR = path.resolve(PROMO_DIR, '..');

const require = createRequire(path.resolve(ROOT_DIR, 'RuoYi-Vue3', 'package.json'));
const { chromium } = require('playwright');

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.mjs': 'application/javascript; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.otf': 'font/otf',
  '.ttf': 'font/ttf',
  '.woff2': 'font/woff2',
  '.svg': 'image/svg+xml',
};

function parseArgs(argv) {
  const args = {
    mode: 'stills',
    shot: '',
    out: '',
    fps: 24,
    width: 1920,
    height: 1080,
    scale: 1.0,
    subframes: 1,
    handleIn: 0,
    handleOut: 0,
    quality: 96,
    crf: 10,
    ffmpeg: '',
    stillsDir: path.join(PROMO_DIR, 'build', 'stills'),
  };
  for (let i = 0; i < argv.length; i += 1) {
    const key = argv[i];
    const next = argv[i + 1];
    if (key === '--mode') { args.mode = next; i += 1; }
    else if (key === '--shot') { args.shot = next; i += 1; }
    else if (key === '--out') { args.out = next; i += 1; }
    else if (key === '--fps') { args.fps = Number(next); i += 1; }
    else if (key === '--width') { args.width = Number(next); i += 1; }
    else if (key === '--height') { args.height = Number(next); i += 1; }
    else if (key === '--scale') { args.scale = Number(next); i += 1; }
    else if (key === '--subframes') { args.subframes = Number(next); i += 1; }
    else if (key === '--handle-in') { args.handleIn = Number(next); i += 1; }
    else if (key === '--handle-out') { args.handleOut = Number(next); i += 1; }
    else if (key === '--quality') { args.quality = Number(next); i += 1; }
    else if (key === '--crf') { args.crf = Number(next); i += 1; }
    else if (key === '--ffmpeg') { args.ffmpeg = next; i += 1; }
    else if (key === '--stills-dir') { args.stillsDir = next; i += 1; }
  }
  return args;
}

function startStaticServer(rootDir) {
  return new Promise((resolve, reject) => {
    const server = http.createServer((req, res) => {
      const reqPath = decodeURIComponent((req.url || '/').split('?')[0]);
      const fullPath = path.resolve(rootDir, '.' + reqPath);
      if (!fullPath.startsWith(rootDir)) {
        res.writeHead(403);
        res.end('Forbidden');
        return;
      }
      fs.readFile(fullPath, (err, data) => {
        if (err) {
          res.writeHead(404);
          res.end('Not found: ' + reqPath);
          return;
        }
        const ext = path.extname(fullPath).toLowerCase();
        res.writeHead(200, { 'Content-Type': MIME[ext] || 'application/octet-stream' });
        res.end(data);
      });
    });
    server.on('error', reject);
    server.listen(0, '127.0.0.1', () => {
      const addr = server.address();
      resolve({ server, url: `http://127.0.0.1:${addr.port}` });
    });
  });
}

function writeBuffer(stream, buf) {
  if (stream.write(buf)) return Promise.resolve();
  return new Promise((resolve, reject) => {
    const onDrain = () => {
      stream.off('error', onErr);
      resolve();
    };
    const onErr = err => {
      stream.off('drain', onDrain);
      reject(err);
    };
    stream.once('drain', onDrain);
    stream.once('error', onErr);
  });
}

async function openFilmPage(browser, baseUrl, width, height, scale) {
  const downScale = width < 1920 ? width / 1920 : 1;
  const vpW = downScale < 1 ? width : 1920;
  const vpH = downScale < 1 ? height : 1080;
  const dpr = downScale < 1 ? 1 : scale;
  const context = await browser.newContext({
    viewport: { width: vpW, height: vpH },
    deviceScaleFactor: dpr,
  });
  const page = await context.newPage();
  const errors = [];
  page.on('pageerror', err => errors.push(`pageerror: ${err.message}`));
  page.on('console', msg => {
    if (msg.type() === 'error') errors.push(`console.error: ${msg.text()}`);
  });
  await page.goto(`${baseUrl}/film/index.html`, { waitUntil: 'networkidle' });
  await page.evaluate(async () => {
    await window.FILM.ready;
  });
  if (downScale < 1) {
    await page.evaluate(k => {
      const st = document.getElementById('stage');
      st.style.transformOrigin = '0 0';
      st.style.transform = `scale(${k})`;
    }, downScale);
  }
  const fontInfo = await page.evaluate(() => {
    const loaded = [];
    for (const f of document.fonts) {
      if (f.status === 'loaded') loaded.push(`${f.family}:${f.weight}`);
    }
    return [...new Set(loaded)];
  });
  if (errors.length > 0) {
    throw new Error('Film page errors:\n' + errors.join('\n'));
  }
  return { context, page, errors, fontInfo };
}

async function renderStills(page, errors, stillsDir) {
  fs.mkdirSync(stillsDir, { recursive: true });
  const plan = [
    ['s01', 2.4, 's01_mid.png'],
    ['s02', 2.0, 's02_a.png'],
    ['s02', 3.9, 's02_b.png'],
    ['s03', 1.9, 's03_outline.png'],
    ['s03', 4.1, 's03_logo.png'],
    ['s04', 2.6, 's04_lit.png'],
    ['s05', 4.8, 's05_prep.png'],
    ['s06', 4.9, 's06_typing.png'],
    ['s06', 6.4, 's06_python.png'],
    ['s07', 4.4, 's07_analytics.png'],
    ['s08', 4.5, 's08_city.png'],
    ['s09', 4.5, 's09_seen.png'],
    ['s10', 5.8, 's10_end.png'],
  ];
  const tStart = Date.now();
  for (const [shotId, sec, fileName] of plan) {
    await page.evaluate(([id, t]) => {
      window.FILM.render(id, t);
    }, [shotId, sec]);
    await page.evaluate(() => new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r))));
    const outPath = path.join(stillsDir, fileName);
    await page.screenshot({ path: outPath, type: 'png' });
    if (errors.length > 0) {
      throw new Error(`Errors during ${shotId}@${sec}: ` + errors.join('; '));
    }
    console.log(`[still] ${fileName} (${shotId} @ ${sec}s)`);
  }
  const elapsed = ((Date.now() - tStart) / 1000).toFixed(2);
  console.log(`[stills] rendered ${plan.length} stills in ${elapsed}s -> ${stillsDir}`);
}

async function renderClip(page, errors, args, shotMeta) {
  const dur = shotMeta.end - shotMeta.start;
  const totalSec = dur + args.handleIn + args.handleOut;
  const totalFrames = Math.round(totalSec * args.fps);
  const sub = Math.max(1, args.subframes);
  const outDir = path.dirname(args.out);
  fs.mkdirSync(outDir, { recursive: true });
  const tmpOut = args.out + '.tmp.mp4';

  const vfParts = [];
  if (sub > 1) {
    const weights = Array(sub).fill('1').join(' ');
    vfParts.push(`tmix=frames=${sub}:weights='${weights}'`);
    vfParts.push(`select='eq(mod(n,${sub}),${sub - 1})'`);
    vfParts.push(`setpts=N/(${args.fps}*TB)`);
  }
  const captureW = args.width < 1920 ? args.width : Math.round(1920 * args.scale);
  const captureH = args.height < 1080 ? args.height : Math.round(1080 * args.scale);
  if (captureW !== args.width || captureH !== args.height) {
    vfParts.push(`scale=${args.width}:${args.height}:flags=lanczos`);
  }
  vfParts.push('scale=in_range=full:out_range=tv:in_color_matrix=bt470bg:out_color_matrix=bt709');
  vfParts.push('format=yuv420p');

  const ffArgs = [
    '-y',
    '-loglevel', 'error',
    '-f', 'image2pipe',
    '-vcodec', 'mjpeg',
    '-framerate', String(args.fps * sub),
    '-i', 'pipe:0',
    '-vf', vfParts.join(','),
    '-r', String(args.fps),
    '-c:v', 'libx264',
    '-preset', 'medium',
    '-crf', String(args.crf),
    '-pix_fmt', 'yuv420p',
    '-color_range', 'tv',
    '-colorspace', 'bt709',
    '-color_primaries', 'bt709',
    '-color_trc', 'bt709',
    '-movflags', '+faststart',
    tmpOut,
  ];

  const ff = spawn(args.ffmpeg, ffArgs, { stdio: ['pipe', 'ignore', 'pipe'] });
  let ffStderr = '';
  ff.stderr.on('data', chunk => { ffStderr += chunk.toString(); });
  const ffDone = new Promise((resolve, reject) => {
    ff.on('error', reject);
    ff.on('close', code => {
      if (code === 0) resolve();
      else reject(new Error(`ffmpeg exited with code ${code}: ${ffStderr}`));
    });
  });

  const t0 = Date.now();
  const shutter = 0.5 / args.fps;
  for (let f = 0; f < totalFrames; f += 1) {
    const baseT = -args.handleIn + f / args.fps;
    for (let k = 0; k < sub; k += 1) {
      const sampleT = sub === 1 ? baseT : baseT + ((k + 0.5) / sub) * shutter;
      await page.evaluate(([id, t]) => {
        window.FILM.render(id, t);
      }, [args.shot, sampleT]);
      const buf = await page.screenshot({ type: 'jpeg', quality: args.quality });
      await writeBuffer(ff.stdin, buf);
    }
    if (errors.length > 0) {
      ff.kill('SIGKILL');
      throw new Error(`Errors rendering ${args.shot} frame ${f}: ` + errors.join('; '));
    }
    if ((f + 1) % 24 === 0 || f + 1 === totalFrames) {
      const elapsed = ((Date.now() - t0) / 1000).toFixed(1);
      const pct = (((f + 1) / totalFrames) * 100).toFixed(0);
      console.log(`[${args.shot}] ${f + 1}/${totalFrames} frames (${pct}%) elapsed=${elapsed}s`);
    }
  }
  ff.stdin.end();
  await ffDone;
  fs.renameSync(tmpOut, args.out);
  const totalElapsed = ((Date.now() - t0) / 1000).toFixed(1);
  console.log(`[${args.shot}] DONE ${totalFrames}f x ${sub}sub -> ${args.out} (${totalElapsed}s)`);
}

async function main() {
  const args = parseArgs(process.argv.slice(2));
  const timeline = JSON.parse(fs.readFileSync(path.join(PROMO_DIR, 'timeline.json'), 'utf8'));
  const { server, url } = await startStaticServer(PROMO_DIR);
  const browser = await chromium.launch({
    headless: true,
    args: ['--disable-dev-shm-usage', '--font-render-hinting=none'],
  });
  try {
    const { context, page, errors, fontInfo } = await openFilmPage(browser, url, args.width, args.height, args.scale);
    console.log('[fonts]', fontInfo.join(', '));
    if (args.mode === 'stills') {
      await renderStills(page, errors, args.stillsDir);
    } else if (args.mode === 'clip') {
      if (!args.shot || !args.out || !args.ffmpeg) {
        throw new Error('clip mode requires --shot, --out, --ffmpeg');
      }
      const shotMeta = timeline.shots.find(s => s.id === args.shot);
      if (!shotMeta) throw new Error(`Unknown shot: ${args.shot}`);
      await renderClip(page, errors, args, shotMeta);
    } else {
      throw new Error(`Unknown mode: ${args.mode}`);
    }
    await context.close();
  } finally {
    await browser.close();
    server.close();
  }
}

main().catch(err => {
  console.error(err.stack || err.message || String(err));
  process.exit(1);
});
