import { test } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';

const source = fs.readFileSync(new URL('../countyExam.vue', import.meta.url), 'utf8');
const initAnswersSource = source.slice(
  source.indexOf('function initAnswers()'),
  source.indexOf('function initTypingStates()', source.indexOf('function initAnswers()'))
);

function setup(submittedAnswers, drafts) {
  const ref = value => ({ value });
  const ctx = {
    answers: ref({}),
    allQuestions: ref([
      { questionId: 1, questionType: 'choice' },
      { questionId: 2, questionType: 'judgment' }
    ]),
    submittedAnswers: ref(submittedAnswers),
    theoryQuestions: ref([
      { questionId: 1, questionType: 'choice' },
      { questionId: 2, questionType: 'judgment' }
    ]),
    localStorage: {
      getItem(key) {
        return drafts[key] ?? null;
      }
    },
    theoryDraftKey: id => String(id),
    normalizeQuestionAnswer: (type, answer) => type === 'judgment' && answer === '正确' ? 'T' : answer
  };
  vm.createContext(ctx);
  vm.runInContext(initAnswersSource, ctx);
  ctx.initAnswers();
  return ctx.answers.value;
}

test('服务器已有理论答案时不被旧本地草稿覆盖', () => {
  const answers = setup(
    { 1: { answer: 'A' } },
    { 1: 'B', 2: 'F' }
  );
  assert.equal(answers[1], 'A');
  assert.equal(answers[2], 'F');
});

test('服务器判断题原值会先规范化', () => {
  const answers = setup({ 2: { answer: '正确' } }, {});
  assert.equal(answers[2], 'T');
});
