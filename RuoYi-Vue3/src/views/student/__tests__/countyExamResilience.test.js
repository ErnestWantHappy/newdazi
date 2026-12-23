import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import { fileURLToPath } from 'node:url';

import {
  isCountyExamClosedMessage,
  validateCountyExamUploadFile
} from '../countyExamSubmitHelpers.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const srcRoot = path.resolve(__dirname, '../../..');

test('validateCountyExamUploadFile 拦截快捷方式、纯文本和无后缀文件并放行合法格式', () => {
  assert.deepEqual(validateCountyExamUploadFile('index.html'), { valid: true, message: '' });
  assert.deepEqual(validateCountyExamUploadFile('work.DOCX'), { valid: true, message: '' });

  const urlRes = validateCountyExamUploadFile('灯塔评测.url');
  assert.equal(urlRes.valid, false);
  assert.ok(urlRes.message.includes('快捷方式'));

  const txtRes = validateCountyExamUploadFile('91.txt');
  assert.equal(txtRes.valid, false);
  assert.ok(txtRes.message.includes('.html'));

  const noExtRes = validateCountyExamUploadFile('我的AI主题网页');
  assert.equal(noExtRes.valid, false);
  assert.ok(noExtRes.message.includes('无扩展名'));
});

test('isCountyExamClosedMessage 识别各类关场与已交卷提示', () => {
  assert.equal(isCountyExamClosedMessage('区域抽测未开启或已关闭'), true);
  assert.equal(isCountyExamClosedMessage('区域抽测已最终提交，不能继续上传'), true);
  assert.equal(isCountyExamClosedMessage('区域抽测作答时间已结束，系统已自动交卷'), true);
  assert.equal(isCountyExamClosedMessage('上传文件不能为空'), false);
});

test('studentSession 在 paused=true 时暂停机位助手轮询，恢复后继续轮询', async () => {
  const source = fs.readFileSync(path.join(srcRoot, 'components/SeatHelper/studentSession.js'), 'utf8')
    .replace(/^import.*$/gm, '')
    .replace('export function', 'function');

  const ref = value => ({ value });
  const user = { id: 101, token: 'tok-1' };
  const paused = ref(true);
  const requests = [];
  const timers = [];
  let startCallback = null;

  const ctx = {
    ref,
    paused,
    window: { addEventListener() {}, removeEventListener() {} },
    provide() {},
    watch: (_get, cb) => { startCallback = cb; },
    onBeforeUnmount() {},
    useUserStore: () => user,
    takeSeatHelperToken: () => null,
    probeLocalSeatHelper: async () => null,
    clearTimeout() {},
    setTimeout: fn => { timers.push(fn); return timers.length; },
    request: async cfg => {
      requests.push(cfg.url);
      return { data: { enabled: true, associated: true } };
    }
  };

  vm.createContext(ctx);
  vm.runInContext(source + '\nprovideStudentSeatSession({ paused });', ctx);

  await startCallback([user.id, user.token, true]);
  assert.equal(requests.length, 0);
  assert.equal(timers.length, 0);

  paused.value = false;
  await startCallback([user.id, user.token, false]);
  assert.equal(requests.length, 1);
  assert.equal(requests[0], '/business/seat-helper/student/status');
});

test('源码契约：抽测页暂停机位轮询、下载防连点且上传带超时保护', () => {
  const layoutSource = fs.readFileSync(path.join(srcRoot, 'layout/StudentLayout.vue'), 'utf8');
  assert.ok(layoutSource.includes('/student/county-exam'));
  assert.ok(layoutSource.includes('paused'));

  const countyExamSource = fs.readFileSync(path.join(srcRoot, 'views/student/countyExam.vue'), 'utf8');
  assert.ok(countyExamSource.includes('materialDownloading'));
  assert.ok(countyExamSource.includes(':http-request='));
  assert.ok(countyExamSource.includes('timeout: 30000'));
  assert.ok(countyExamSource.includes('isCountyExamClosedMessage'));

  const downloadSource = fs.readFileSync(path.join(srcRoot, 'plugins/download.js'), 'utf8');
  assert.ok(downloadSource.includes('timeout: 25000'));
});
