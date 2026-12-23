import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

import {
  HTML_PREVIEW_MAX_BYTES,
  buildCountyExamHtmlPreviewDocument,
  decodeHtmlPreviewBytes,
  isCountyExamHtmlFile
} from '../../../../utils/countyExamHtmlPreview.js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const gradingVuePath = path.resolve(__dirname, '../grading.vue');

test('isCountyExamHtmlFile 仅识别 html/htm 文件路径', () => {
  assert.equal(isCountyExamHtmlFile('/profile/upload/county-exam/4/992493/uuid/index.html'), true);
  assert.equal(isCountyExamHtmlFile('/profile/upload/work.HTM?v=1#top'), true);
  assert.equal(isCountyExamHtmlFile('/profile/upload/work.docx'), false);
  assert.equal(isCountyExamHtmlFile(''), false);
  assert.equal(isCountyExamHtmlFile(null), false);
});

test('decodeHtmlPreviewBytes 支持 UTF-8、BOM、GBK，并拦截超限与二进制内容', () => {
  const utf8Html = '<!DOCTYPE html><html><head><title>我的AI主题网页</title></head><body><h2>AI就在身边</h2></body></html>';
  assert.equal(decodeHtmlPreviewBytes(new TextEncoder().encode(utf8Html)), utf8Html);

  const utf8Bytes = new TextEncoder().encode(utf8Html);
  const withBom = new Uint8Array(utf8Bytes.length + 3);
  withBom.set([0xef, 0xbb, 0xbf], 0);
  withBom.set(utf8Bytes, 3);
  assert.equal(decodeHtmlPreviewBytes(withBom), utf8Html);

  // GBK 字节序列：<title>人工智能</title>
  const gbkBytes = new Uint8Array([
    0x3c, 0x74, 0x69, 0x74, 0x6c, 0x65, 0x3e,
    0xc8, 0xcb, 0xb9, 0xa4, 0xd6, 0xc7, 0xc4, 0xdc,
    0x3c, 0x2f, 0x74, 0x69, 0x74, 0x6c, 0x65, 0x3e
  ]);
  assert.equal(decodeHtmlPreviewBytes(gbkBytes), '<title>人工智能</title>');

  const tooLarge = new Uint8Array(HTML_PREVIEW_MAX_BYTES + 1);
  assert.throws(() => decodeHtmlPreviewBytes(tooLarge), /2 MiB/);

  const binaryBytes = new Uint8Array([0x3c, 0x68, 0x74, 0x6d, 0x6c, 0x3e, 0x00]);
  assert.throws(() => decodeHtmlPreviewBytes(binaryBytes), /文件内容异常/);
});

test('buildCountyExamHtmlPreviewDocument 注入严格 CSP 并保留 DOCTYPE 在文档首位', () => {
  const doc = buildCountyExamHtmlPreviewDocument('<!DOCTYPE html><html><body><h1>测试</h1></body></html>');
  assert.ok(doc.startsWith('<!DOCTYPE html><meta http-equiv="Content-Security-Policy"'));
  assert.ok(doc.includes("default-src 'none'"));
  assert.ok(doc.includes("connect-src 'none'"));
});

test('grading.vue 使用无同源权限沙箱渲染并保留源码切换', () => {
  const source = fs.readFileSync(gradingVuePath, 'utf8');
  assert.ok(source.includes('sandbox="allow-scripts"'));
  assert.equal(source.includes('allow-same-origin'), false);
  assert.ok(source.includes('网页效果'));
  assert.ok(source.includes('源码'));
  assert.ok(source.includes('网页可预览'));
  assert.ok(source.includes('html-work-frame'));
  assert.ok(source.includes('html-source-work'));
});
