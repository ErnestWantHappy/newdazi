import test from 'node:test'
import assert from 'node:assert/strict'
import { applyGroupedRandomShuffle, groupTheoryQuestionsForDisplay } from '../questionGroupShuffle.js'

function makeSampleQuestions() {
  return [
    { questionId: 1, questionType: 'typing', questionContent: '打字1' },
    { questionId: 10, questionType: 'choice', contextId: null, questionContent: '单题A' },
    { questionId: 11, questionType: 'choice', contextId: null, questionContent: '单题B' },
    { questionId: 21, questionType: 'choice', contextId: 100, contextOrder: 2, contextContent: '情境1材料', questionContent: '情境1-题2' },
    { questionId: 20, questionType: 'choice', contextId: 100, contextOrder: 1, contextContent: '情境1材料', questionContent: '情境1-题1' },
    { questionId: 30, questionType: 'choice', contextId: 200, contextOrder: 1, contextContent: '情境2材料', questionContent: '情境2-题1' },
    { questionId: 31, questionType: 'choice', contextId: 200, contextOrder: 2, contextContent: '情境2材料', questionContent: '情境2-题2' },
    { questionId: 40, questionType: 'judgment', questionContent: '判断1' }
  ]
}

test('模式1随机排序时同情境小题保持连续且内部顺序不变', () => {
  const result = applyGroupedRandomShuffle(makeSampleQuestions(), { shuffleMode: 1 }, 101, 202)
  const choices = result.filter(q => q.questionType === 'choice')
  assert.equal(choices.length, 6)
  const idx1 = choices.findIndex(q => q.questionId === 20)
  assert.equal(choices[idx1 + 1].questionId, 21)
  const idx2 = choices.findIndex(q => q.questionId === 30)
  assert.equal(choices[idx2 + 1].questionId, 31)
})

test('模式2随机抽题支持同时抽取指定数量普通单题与指定数量情境组', () => {
  const result = applyGroupedRandomShuffle(makeSampleQuestions(), {
    shuffleMode: 2,
    randomChoiceCount: 1,
    randomContextCount: 1,
    randomJudgmentCount: 1
  }, 102, 203)
  const choices = result.filter(q => q.questionType === 'choice')
  const standalone = choices.filter(q => q.contextId == null)
  const contextual = choices.filter(q => q.contextId != null)
  assert.equal(standalone.length, 1)
  assert.equal(contextual.length, 2)
  assert.equal(contextual[0].contextId, contextual[1].contextId)
  assert.equal(contextual[0].contextOrder, 1)
  assert.equal(contextual[1].contextOrder, 2)
})

test('模式2当randomContextCount为0时所有情境组必考，仅抽取普通单题', () => {
  const result = applyGroupedRandomShuffle(makeSampleQuestions(), {
    shuffleMode: 2,
    randomChoiceCount: 1,
    randomContextCount: 0,
    randomJudgmentCount: 1
  }, 103, 204)
  const choices = result.filter(q => q.questionType === 'choice')
  assert.equal(choices.filter(q => q.contextId == null).length, 1)
  assert.equal(choices.filter(q => q.contextId != null).length, 4)
})

test('学生渲染聚合把同情境连续小题合并成一个情境块并保持总题号递增', () => {
  const ordered = applyGroupedRandomShuffle(makeSampleQuestions(), { shuffleMode: 0 }, 1, 1)
  const theory = ordered.filter(q => q.questionType === 'choice' || q.questionType === 'judgment')
  const blocks = groupTheoryQuestionsForDisplay(theory)
  const ctxBlocks = blocks.filter(b => b.isContext)
  assert.equal(ctxBlocks.length, 2)
  assert.equal(ctxBlocks[0].items.length, 2)
  assert.equal(ctxBlocks[0].items[0].question.questionId, 20)
  assert.equal(ctxBlocks[0].items[1].question.questionId, 21)
})
