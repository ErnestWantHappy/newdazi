import test from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import vm from 'node:vm'

const source = readFileSync(new URL('../index.vue', import.meta.url), 'utf8')
function harness() {
  let resolveSubmit
  const c = vm.createContext({
    typingQuestions: { value: [{ questionId: 1, typingDuration: 5, questionContent: '测试原文' }] },
    allQuestions: { value: [{ questionId: 1, typingDuration: 5, questionContent: '测试原文' }] },
    typingStates: { value: {} }, answers: { value: {} }, timerIntervals: {},
    submittedAnswers: { value: { 1: { score: 80, answer: '测试', typingSpeed: 24, accuracyRate: 98, completionRate: 50 } } },
    lessonId: { value: 10 }, typingRevision: { value: 2 },
    typingRankEnabled: { value: true }, typingRankReady: { value: {} },
    typingRankRefreshTokens: { value: {} }, typingRankStartSeq: {},
    bumpTypingRankRefresh(qid) { c.typingRankRefreshTokens.value[qid] = (c.typingRankRefreshTokens.value[qid] || 0) + 1 },
    startTypingRank: () => Promise.resolve({ data: { enabled: true } }),
    markQuestionWorking() {}, clearInterval() {}, setInterval: () => 1,
    nextTick: () => {}, ElMessage: { success() {}, error() {} },
    submitAnswersApi: () => new Promise(resolve => { resolveSubmit = resolve })
  })
  vm.runInContext(source.slice(source.indexOf('function initTypingStates()'), source.indexOf('// 手动点击提交')), c)
  // 运行真实聚合表达式，重打过程中最高分仍应计入课程。
  const total = source.slice(source.indexOf('const typingMyScore = computed('), source.indexOf('// 上传配置'))
  c.computed = fn => ({ get value() { return fn() } })
  vm.runInContext(total + '\nglobalThis.total = typingMyScore', c)
  c.initTypingStates()
  return { c, finish: result => resolveSubmit(result) }
}

test('自主重打期间继续保留最高分，刷新恢复最高分对应统计', () => {
  const { c } = harness()
  assert.equal(c.total.value, 80)
  assert.equal(c.typingStates.value[1].speed, 24)
  c.restartTyping(1)
  assert.equal(c.typingStates.value[1].submitted, false)
  assert.equal(c.total.value, 80)
  assert.equal(c.typingStates.value[1].bestSpeed, 24)
})

test('重打低分采用服务端最高记录，多题响应不把总分当单题分', async () => {
  const { c, finish } = harness()
  c.restartTyping(1)
  c.autoSubmitTyping(1)
  finish({ totalScore: 150, typingResults: { 1: { score: 80, answer: '测试', typingSpeed: 24, accuracyRate: 98, completionRate: 50 } } })
  await new Promise(resolve => setImmediate(resolve))
  assert.equal(c.total.value, 80)
  assert.equal(c.typingStates.value[1].bestSpeed, 24)
  c.initTypingStates()
  assert.equal(c.typingStates.value[1].speed, 24)
})

test('教师新轮清分后旧提交响应不能恢复最高分', async () => {
  const { c, finish } = harness()
  c.restartTyping(1)
  c.autoSubmitTyping(1)
  c.typingRevision.value = 3
  c.typingStates.value = {}
  c.submittedAnswers.value = {}
  c.initTypingStates()
  finish({ totalScore: 80 })
  await new Promise(resolve => setImmediate(resolve))
  assert.equal(c.total.value, null)
})

test('静默刷新不把学生刚打完的内容改回服务端历史最佳旧答案', async () => {
  const { c, finish } = harness()
  c.restartTyping(1)
  c.answers.value[1] = '测试原文'
  c.autoSubmitTyping(1)
  // 服务端按历史最佳保存：重打低分时返回的仍是更短的旧答案。
  finish({ totalScore: 150, typingResults: { 1: { score: 80, answer: '测试', typingSpeed: 24, accuracyRate: 98, completionRate: 50 } } })
  await new Promise(resolve => setImmediate(resolve))
  c.initTypingStates()
  assert.equal(c.answers.value[1], '测试原文')
  // 统计仍以服务端记录为准，不影响最高分口径。
  assert.equal(c.typingStates.value[1].speed, 24)
})

test('重新打字先重置榜计时后再开启上报，接口失败不销毁榜单，交卷立刻刷新', async () => {
  const { c, finish } = harness()
  c.restartTyping(1)
  assert.equal(c.typingRankReady.value[1], false)
  await new Promise(resolve => setImmediate(resolve))
  assert.equal(c.typingRankReady.value[1], true)
  const afterStart = c.typingRankRefreshTokens.value[1]
  assert.ok(afterStart >= 1)

  c.startTypingRank = () => Promise.reject(new Error('network jitter'))
  c.restartTyping(1)
  await new Promise(resolve => setImmediate(resolve))
  assert.equal(c.typingRankEnabled.value, true)
  assert.equal(c.typingRankReady.value[1], false)

  c.autoSubmitTyping(1)
  finish({ totalScore: 85, typingResults: { 1: { score: 85, answer: '测试原文', typingSpeed: 48, accuracyRate: 100, completionRate: 100 } } })
  await new Promise(resolve => setImmediate(resolve))
  assert.equal(c.typingRankReady.value[1], false)
  assert.equal(c.typingRankRefreshTokens.value[1], afterStart + 1)
})
