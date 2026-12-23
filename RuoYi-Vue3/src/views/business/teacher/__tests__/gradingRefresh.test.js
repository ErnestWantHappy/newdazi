import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';

// 直接执行页面函数，使用可控延迟模拟真实请求交错，避免测试一份复制的实现。
const source = fs.readFileSync(new URL('../grading.vue', import.meta.url), 'utf8');
function extract(start, end) {
    return source.slice(source.indexOf(start), source.indexOf(end, source.indexOf(start)));
}
function setup() {
    const row = id => ({ studentId: id, answerId: id + 10, studentNo: id,
        submitted: true, score: null, practicalVersionId: id, maxScore: 10 });
    const a = row(1), b = row(2);
    const requests = [], grades = [], messages = [];
    const ref = value => ({ value });
    const ctx = {
        document: { fullscreenElement: null },
        selectedLessonId: ref(1), selectedQuestionId: ref(1), selectedClassCode: ref('1'),
        loadFailed: ref(false),
        classes: ref([{ classCode: '1', entryYear: '2024' }]),
        currentStudent: ref(a), currentIndex: ref(0), submissions: ref([a, b]),
        submissionsRequestSeq: 0, loading: ref(false), submitting: ref(false),
        gradingSnapshotStale: ref(false), currentScore: ref(8), previewUrl: ref('A'),
        deadlineStatus: ref({ canGrade: true }), useItemScoring: ref(false),
        gradingInputMode: ref('NUMERIC'), overallStarCount: ref(0), itemStarCounts: ref({}),
        getPracticalSubmissions: () => new Promise(resolve => requests.push(resolve)),
        gradeSubmission: data => new Promise((resolve, reject) => grades.push({ data, resolve, reject })),
        loadDuplicates() {},
        restoreLatestAiJob() {}, syncClassroomSocket() {}, loadDeadlineStatus() {},
        refreshSelectedAttachmentPreview() { ctx.previewUrl.value = String(ctx.currentStudent.value.studentId); },
        selectStudent(student, index) {
            ctx.currentStudent.value = student; ctx.currentIndex.value = index;
            ctx.currentScore.value = student.score; ctx.gradingSnapshotStale.value = false;
            ctx.refreshSelectedAttachmentPreview();
        },
        ElMessage: Object.fromEntries(['error', 'warning', 'success', 'info'].map(k => [k, m => messages.push(m)])),
        questions: ref([{ questionId: 1 }]), isFullscreen: ref(false), autoFocusItem() {},
        isCurrentPython: ref(false)
    };
    vm.createContext(ctx);
    vm.runInContext(extract('function loadSubmissions(options = {})', 'const gradedCount'), ctx);
    vm.runInContext(extract('async function submitScore()', 'async function returnCurrentTask()'), ctx);
    vm.runInContext(extract('function dialogAppendTo()', '// 全屏处理'), ctx);
    vm.runInContext(extract('async function returnCurrentTask()', 'function getPreviewStatusText'), ctx);
    vm.runInContext(extract('async function nextSubmittedStudent()', 'function prevStudent()'), ctx);
    return { ctx, a, b, requests, grades, messages };
}

test('最后一名首次建答题行后接受本次保存快照，不锁提交', async () => {
    const { ctx, a, b, requests, grades } = setup();
    b.answerId = 20;
    a.score = 8;
    ctx.selectStudent(b, 1); ctx.currentScore.value = 7;
    const saving = ctx.submitScore(); grades[0].resolve(); await saving;
    requests.at(-1)({ data: [a, { ...b, answerId: 99, score: 7 }] });
    await new Promise(resolve => setImmediate(resolve));
    assert.equal(ctx.loadFailed.value, false);
    assert.equal(ctx.gradingSnapshotStale.value, false);
    assert.equal(ctx.currentStudent.value.answerId, 99);
    assert.equal(ctx.currentScore.value, 7);
});

test('两个空answerId学生保存期间换人不会误写另一人成绩或自动跳转', async () => {
    const { ctx, a, b, grades, requests } = setup();
    a.answerId = null; b.answerId = null;
    ctx.isCurrentPython.value = true;
    a.systemSubmissionId = 1; b.systemSubmissionId = 2;
    const saving = ctx.submitScore();
    ctx.selectStudent(b, 1);
    grades[0].resolve(); await saving;
    assert.equal(a.score, 8);
    assert.equal(b.score, null);
    assert.equal(ctx.currentStudent.value.studentId, 2);
    requests.at(-1)({ data: [{ ...a, answerId: 99 }, { ...b, score: 5 }] });
    await new Promise(resolve => setImmediate(resolve));
    assert.equal(ctx.gradingSnapshotStale.value, true, '换人后的外部变化仍须保护');
    assert.equal(ctx.currentStudent.value.studentId, 2, '不能自动跳回已批改学生');
});

test('迟到刷新保持当前学生、输入和对应预览', async () => {
    const { ctx, a, b, requests } = setup();
    const pending = ctx.loadSubmissions({ silent: true });
    ctx.selectStudent(b, 1); ctx.currentScore.value = 6;
    requests[0]({ data: [{ ...a }, { ...b }] }); await pending;
    assert.equal(ctx.currentStudent.value.studentId, 2);
    assert.equal(ctx.currentScore.value, 6);
    assert.equal(ctx.previewUrl.value, '2');
});

test('提交废弃旧请求，保存后切到下一位且成绩不回退', async () => {
    const { ctx, a, b, requests, grades } = setup();
    const pending = ctx.loadSubmissions({ silent: true });
    const saving = ctx.submitScore();
    assert.equal(grades.length, 1);
    assert.equal(ctx.loadSubmissions({ silent: true }), undefined);
    grades[0].resolve(); await saving;
    requests[0]({ data: [{ ...a, score: null }, { ...b }] }); await pending;
    assert.equal(ctx.currentStudent.value.studentId, 2);
    assert.equal(ctx.submissions.value[0].score, 8);
    assert.equal(requests.length, 2);
});

for (const changed of [{ score: 5 }, { practicalVersionId: 99 }, { answerId: 99 }, { studentAnswer: 'new' }]) {
    test(`外部变化保留评分快照并阻止提交 ${JSON.stringify(changed)}`, async () => {
        const { ctx, a, b, requests, grades } = setup();
        const pending = ctx.loadSubmissions({ silent: true });
        requests[0]({ data: [{ ...a, ...changed }, b] }); await pending;
        assert.equal(ctx.gradingSnapshotStale.value, true);
        assert.equal(ctx.currentStudent.value, a);
        assert.equal(ctx.currentScore.value, 8);
        await ctx.submitScore(); assert.equal(grades.length, 0);
        const reload = ctx.reloadCurrentSubmission();
        requests[1]({ data: [{ ...a, ...changed }, b] }); await reload;
        assert.equal(ctx.gradingSnapshotStale.value, false);
        for (const key of Object.keys(changed)) assert.equal(ctx.currentStudent.value[key], changed[key]);
    });
}

test('保存失败不跳转，重复点击只发一次保存', async () => {
    const { ctx, grades } = setup();
    const saving = ctx.submitScore(); await ctx.submitScore();
    assert.equal(grades.length, 1);
    grades[0].reject(new Error('conflict')); await saving;
    assert.equal(ctx.currentStudent.value.studentId, 1);
    assert.equal(ctx.submitting.value, false);
});

test('连续两人提交保留两人成绩并明确批改结束', async () => {
    const { ctx, grades, requests, messages, a, b } = setup();
    const first = ctx.submitScore(); grades[0].resolve(); await first;
    ctx.currentScore.value = 7;
    const second = ctx.submitScore(); grades[1].resolve(); await second;
    requests[0]({ data: [{ ...a, score: 8 }, { ...b, score: null }] });
    await Promise.resolve();
    assert.equal(ctx.submissions.value[0].score, 8);
    assert.equal(ctx.submissions.value[1].score, 7);
    assert.equal(ctx.currentStudent.value.studentId, 2);
    assert.ok(messages.some(m => m.includes('本题已批改完成')));
});

test('名单加载中不允许提交，静默轮询不能抢占主动重载', async () => {
    const { ctx, requests, grades } = setup();
    ctx.loadSubmissions();
    ctx.loadSubmissions({ silent: true }); await ctx.submitScore();
    assert.equal(requests.length, 1); assert.equal(grades.length, 0);
});

test('退回确认期间切换学生，仍只退回点击时的学生', async () => {
    const { ctx, a, b, messages } = setup();
    const fullscreenElement = {};
    ctx.document.fullscreenElement = fullscreenElement;
    a.score = 0; a.canReturn = true; a.studentAnswer = 'current-work';
    let confirm, finish;
    const calls = [];
    ctx.ElMessageBox = { confirm: (_message, _title, options) => new Promise(resolve => {
        assert.equal(options.appendTo, fullscreenElement);
        confirm = resolve;
    }) };
    ctx.returnClassroomTask = data => { calls.push(data); return new Promise(resolve => { finish = resolve; }); };
    const pending = ctx.returnCurrentTask();
    assert.equal(ctx.submitting.value, true);
    await ctx.returnCurrentTask();
    ctx.selectStudent(b, 1);
    confirm(); await new Promise(resolve => setImmediate(resolve));
    assert.equal(calls.length, 1);
    assert.equal(calls[0].studentId, a.studentId);
    assert.equal(calls[0].expectedScore, 0);
    assert.equal(calls[0].expectedAnswer, 'current-work');
    finish(); await pending;
    assert.equal(a.taskState, 'RETURNED');
    assert.equal(b.taskState, undefined);
    assert.equal(messages.at(-1).appendTo, fullscreenElement);
    assert.equal(ctx.submitting.value, false);
});

test('取消退回不调用接口，恢复按钮', async () => {
    const { ctx, messages } = setup();
    ctx.currentStudent.value.score = 0; ctx.currentStudent.value.canReturn = true;
    let appendTo;
    ctx.ElMessageBox = { confirm: (_message, _title, options) => {
        appendTo = options.appendTo;
        return Promise.reject('cancel');
    } };
    ctx.returnClassroomTask = () => assert.fail('不应发送退回');
    await ctx.returnCurrentTask();
    assert.equal(appendTo, undefined);
    assert.equal(messages.length, 0);
    assert.equal(ctx.submitting.value, false);
});

test('未批改学生无需退回，不发送退回请求', async () => {
    const { ctx } = setup();
    ctx.ElMessageBox = { confirm: () => assert.fail('未批改作品不应要求退回确认') };
    ctx.returnClassroomTask = () => assert.fail('未批改作品不应退回');
    await ctx.returnCurrentTask();
    assert.equal(ctx.submitting.value, false);
});
