import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';

const source = fs.readFileSync(new URL('../grading.vue', import.meta.url), 'utf8');

function extract(start, end) {
    const startIdx = source.indexOf(start);
    assert.ok(startIdx >= 0, `未找到源码片段起点: ${start}`);
    const endIdx = source.indexOf(end, startIdx);
    assert.ok(endIdx > startIdx, `未找到源码片段终点: ${end}`);
    return source.slice(startIdx, endIdx);
}

function setup() {
    const ctx = { Date, Array, String };
    vm.createContext(ctx);
    vm.runInContext(extract('const STUCK_PREVIEW_TIMEOUT_MS =', 'const gradeGroups'), ctx);
    vm.runInContext(extract('function isUnconvertibleError(errorMessage)', 'const failedSubmissionCount'), ctx);
    vm.runInContext(extract('function getPreviewStatusText(student)', 'function getPreviewStatusClass'), ctx);
    return ctx;
}

test('retryCount 达到 3 的普通失败附件仍应允许人工重转', () => {
    const ctx = setup();
    const student = {
        submitted: true,
        submitTime: new Date(Date.now() - 2 * 60 * 1000).toISOString(),
        attachments: [{
            fileKind: 'OFFICE',
            normalizedStatus: 'failed',
            normalizedRetryCount: 3,
            previewStatus: 'failed',
            previewRetryCount: 3,
            previewErrorMessage: 'PDF 文件生成失败'
        }]
    };
    assert.equal(ctx.isRecoverablePreview(student), true);
    assert.equal(ctx.getPreviewStatusText(student), '转换失败，已重试3次');
});

test('超时 10 分钟的 pending/converting 包括 OFFICE previewStatus 均可重转，5 分钟内受保护', () => {
    const ctx = setup();
    const elevenMinutesAgo = new Date(Date.now() - 11 * 60 * 1000).toISOString();
    const threeMinutesAgo = new Date(Date.now() - 3 * 60 * 1000).toISOString();

    const stuckNormPending = {
        submitted: true,
        submitTime: elevenMinutesAgo,
        attachments: [{
            fileKind: 'PDF',
            normalizedStatus: 'pending',
            normalizedLastRetryTime: elevenMinutesAgo
        }]
    };
    const stuckOfficePreview = {
        submitted: true,
        submitTime: elevenMinutesAgo,
        attachments: [{
            fileKind: 'OFFICE',
            normalizedStatus: 'success',
            previewStatus: 'pending',
            previewLastRetryTime: elevenMinutesAgo
        }]
    };
    const freshConverting = {
        submitted: true,
        submitTime: threeMinutesAgo,
        attachments: [{
            fileKind: 'OFFICE',
            normalizedStatus: 'converting',
            normalizedLastRetryTime: threeMinutesAgo,
            previewStatus: 'converting',
            previewLastRetryTime: threeMinutesAgo
        }]
    };

    assert.equal(ctx.isRecoverablePreview(stuckNormPending), true);
    assert.equal(ctx.isRecoverablePreview(stuckOfficePreview), true);
    assert.equal(ctx.isRecoverablePreview(freshConverting), false);
});

test('不可转换毒文件明确拦截重转并显示“文件无法转换”', () => {
    const ctx = setup();
    const unconvertiblePreview = {
        submitted: true,
        attachments: [{
            fileKind: 'OFFICE',
            normalizedStatus: 'failed',
            previewStatus: 'failed',
            previewRetryCount: 3,
            previewErrorMessage: '该文件无法转换为预览，请检查文件是否损坏'
        }]
    };
    const isolatedNormalized = {
        submitted: true,
        attachments: [{
            fileKind: 'OFFICE',
            normalizedStatus: 'failed',
            normalizedErrorMessage: '文件内容异常，已隔离'
        }]
    };

    assert.equal(ctx.isRecoverablePreview(unconvertiblePreview), false);
    assert.equal(ctx.getPreviewStatusText(unconvertiblePreview), '文件无法转换');
    assert.equal(ctx.isRecoverablePreview(isolatedNormalized), false);
});

test('normalizedStatus 为 unsupported 的附件不进入重转范围', () => {
    const ctx = setup();
    const student = {
        submitted: true,
        attachments: [{
            fileKind: 'ARCHIVE',
            normalizedStatus: 'unsupported'
        }]
    };
    assert.equal(ctx.isRecoverablePreview(student), false);
});

test('effectivePreviewStatus 优先取主附件状态，消除左侧名单陈旧状态', () => {
    const ctx = setup();
    const staleFailedStudent = {
        submitted: true,
        previewStatus: 'pending',
        attachments: [{
            fileKind: 'OFFICE',
            normalizedStatus: 'pending',
            previewStatus: 'failed',
            previewRetryCount: 2
        }]
    };
    const syncedSuccessStudent = {
        submitted: true,
        previewStatus: 'pending',
        attachments: [{
            fileKind: 'OFFICE',
            normalizedStatus: 'success',
            previewStatus: 'success'
        }]
    };

    assert.equal(ctx.effectivePreviewStatus(staleFailedStudent), 'failed');
    assert.equal(ctx.getPreviewStatusText(staleFailedStudent), '转换失败，已重试2次');
    assert.equal(ctx.effectivePreviewStatus(syncedSuccessStudent), 'success');
    assert.equal(ctx.getPreviewStatusText(syncedSuccessStudent), '可预览');
});

test('旧结构 Word 作品按预览路径与卡死时间判定重转资格', () => {
    const ctx = setup();
    const elevenMinutesAgo = new Date(Date.now() - 11 * 60 * 1000).toISOString();

    const legacyStuck = {
        submitted: true,
        studentAnswer: '/profile/upload/2026/11/20/demo.docx',
        previewPath: null,
        previewStatus: 'pending',
        submitTime: elevenMinutesAgo
    };
    const legacyDone = {
        submitted: true,
        studentAnswer: '/profile/upload/2026/11/20/demo.docx',
        previewPath: '/profile/upload/2026/11/20/demo.pdf',
        previewStatus: 'pending',
        submitTime: elevenMinutesAgo
    };

    assert.equal(ctx.isRecoverablePreview(legacyStuck), true);
    assert.equal(ctx.isRecoverablePreview(legacyDone), false);
});
