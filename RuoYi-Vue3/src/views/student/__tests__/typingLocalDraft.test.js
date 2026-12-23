import test from 'node:test'
import assert from 'node:assert/strict'
import {
  clearTypingLocalDraft,
  loadTypingLocalDraft,
  MAX_DRAFT_AGE_MS,
  parseServerSubmitTimeMs,
  resolveTypingDraftRestore,
  saveTypingLocalDraft,
} from '../typingLocalDraft.js'

function memoryStorage() {
  const map = new Map()
  return {
    getItem: (k) => (map.has(k) ? map.get(k) : null),
    setItem: (k, v) => map.set(k, String(v)),
    removeItem: (k) => map.delete(k),
    keys: () => Array.from(map.keys()),
  }
}

test('同机跨账号、跨课程与跨题目草稿严格隔离', () => {
  const storage = memoryStorage()
  const now = 1_700_000_000_000
  saveTypingLocalDraft({
    ownerUserId: '1040',
    lessonId: 991303,
    questionId: 992441,
    typingRevision: 0,
    text: '学生A打的文字',
    elapsedSeconds: 45,
    durationLimit: 600,
    savedAt: now,
  }, storage)

  assert.equal(loadTypingLocalDraft({ ownerUserId: '1041', lessonId: 991303, questionId: 992441, typingRevision: 0, now }, storage), null)
  assert.equal(loadTypingLocalDraft({ ownerUserId: '1040', lessonId: 991304, questionId: 992441, typingRevision: 0, now }, storage), null)
  assert.equal(loadTypingLocalDraft({ ownerUserId: '1040', lessonId: 991303, questionId: 992442, typingRevision: 0, now }, storage), null)

  const loaded = loadTypingLocalDraft({ ownerUserId: '1040', lessonId: 991303, questionId: 992441, typingRevision: 0, now }, storage)
  assert.equal(loaded.text, '学生A打的文字')
})

test('教师发起打字重做(typingRevision变更)或超24小时自动清理旧草稿', () => {
  const storage = memoryStorage()
  const now = 1_700_000_000_000
  saveTypingLocalDraft({
    ownerUserId: '1040',
    lessonId: 10,
    questionId: 20,
    typingRevision: 1,
    text: '第一轮内容',
    elapsedSeconds: 30,
    durationLimit: 300,
    savedAt: now,
  }, storage)

  assert.equal(loadTypingLocalDraft({ ownerUserId: '1040', lessonId: 10, questionId: 20, typingRevision: 2, now }, storage), null)
  assert.equal(storage.keys().length, 0)

  saveTypingLocalDraft({
    ownerUserId: '1040',
    lessonId: 10,
    questionId: 20,
    typingRevision: 2,
    text: '过期内容',
    elapsedSeconds: 30,
    durationLimit: 300,
    savedAt: now,
  }, storage)
  assert.equal(
    loadTypingLocalDraft({ ownerUserId: '1040', lessonId: 10, questionId: 20, typingRevision: 2, now: now + MAX_DRAFT_AGE_MS + 1 }, storage),
    null
  )
  assert.equal(storage.keys().length, 0)
})

test('服务端已有提交记录优先防竞态：普通草稿一律清理，重打草稿发现服务端有更新提交也清理', () => {
  const storage = memoryStorage()
  const t0 = 1_700_000_000_000
  saveTypingLocalDraft({
    ownerUserId: '1040',
    lessonId: 10,
    questionId: 20,
    typingRevision: 0,
    text: '未交草稿',
    elapsedSeconds: 50,
    durationLimit: 300,
    savedAt: t0 + 10_000,
  }, storage)
  const regularDraft = loadTypingLocalDraft({ ownerUserId: '1040', lessonId: 10, questionId: 20, typingRevision: 0, now: t0 + 15_000 }, storage)
  assert.deepEqual(
    resolveTypingDraftRestore({ draft: regularDraft, hasSubmitted: true, serverSubmitTimeMs: t0 + 5_000, durationLimit: 300, now: t0 + 15_000 }),
    { action: 'clear' }
  )

  clearTypingLocalDraft('1040', 10, 20, storage)
  saveTypingLocalDraft({
    ownerUserId: '1040',
    lessonId: 10,
    questionId: 20,
    typingRevision: 0,
    text: '重打中的草稿',
    elapsedSeconds: 20,
    durationLimit: 300,
    isRetry: true,
    baselineServerSubmitTimeMs: t0,
    savedAt: t0 + 10_000,
  }, storage)
  const retryDraft = loadTypingLocalDraft({ ownerUserId: '1040', lessonId: 10, questionId: 20, typingRevision: 0, now: t0 + 20_000 }, storage)

  // 服务端提交时间戳未变，允许继续恢复重打草稿
  const keepRetry = resolveTypingDraftRestore({ draft: retryDraft, hasSubmitted: true, serverSubmitTimeMs: t0, durationLimit: 300, now: t0 + 20_000 })
  assert.equal(keepRetry.action, 'restore_active')
  assert.equal(keepRetry.isRetry, true)

  // 另一标签页产生了更新提交，立即作废本地重打草稿
  const clearedRetry = resolveTypingDraftRestore({ draft: retryDraft, hasSubmitted: true, serverSubmitTimeMs: t0 + 30_000, durationLimit: 300, now: t0 + 35_000 })
  assert.deepEqual(clearedRetry, { action: 'clear' })
})

test('交卷撞上掉线产生的 pendingSubmit 草稿恢复为只读待补交，不继续计时', () => {
  const storage = memoryStorage()
  const now = 1_700_000_000_000
  saveTypingLocalDraft({
    ownerUserId: '1040',
    lessonId: 10,
    questionId: 20,
    typingRevision: 0,
    text: '完整打完的段落',
    elapsedSeconds: 180,
    durationLimit: 300,
    pendingSubmit: true,
    savedAt: now,
  }, storage)
  const draft = loadTypingLocalDraft({ ownerUserId: '1040', lessonId: 10, questionId: 20, typingRevision: 0, now: now + 600_000 }, storage)
  const res = resolveTypingDraftRestore({ draft, hasSubmitted: false, durationLimit: 300, now: now + 600_000 })
  assert.equal(res.action, 'restore_pending_submit')
  assert.equal(res.elapsedSeconds, 180)
  assert.equal(res.timeLeft, 120)
  assert.equal(res.text, '完整打完的段落')
})

test('打字中途刷新计时严格单调递增且限制宽限次数与累计时长防刷分', () => {
  const storage = memoryStorage()
  let now = 1_700_000_000_000
  saveTypingLocalDraft({
    ownerUserId: '1040',
    lessonId: 10,
    questionId: 20,
    typingRevision: 0,
    text: '第一段',
    elapsedSeconds: 100,
    durationLimit: 300,
    savedAt: now,
  }, storage)

  // 同轮保存不能因为传入更小的 elapsedSeconds 而回退时间
  saveTypingLocalDraft({
    ownerUserId: '1040',
    lessonId: 10,
    questionId: 20,
    typingRevision: 0,
    text: '第一段+',
    elapsedSeconds: 10,
    durationLimit: 300,
    savedAt: now + 1000,
  }, storage)
  let draft = loadTypingLocalDraft({ ownerUserId: '1040', lessonId: 10, questionId: 20, typingRevision: 0, now: now + 1000 }, storage)
  assert.equal(draft.elapsedSeconds, 100)

  // 第 1 次掉线 60 秒：最多宽限 45 秒，超出 15 秒计入耗时 => 100 + 15 = 115s
  now += 61_000
  const r1 = resolveTypingDraftRestore({ draft, hasSubmitted: false, durationLimit: 300, now })
  assert.equal(r1.action, 'restore_active')
  assert.equal(r1.elapsedSeconds, 115)
  assert.equal(r1.restoreCount, 1)
  assert.equal(r1.totalGraceSeconds, 45)

  saveTypingLocalDraft({
    ownerUserId: '1040',
    lessonId: 10,
    questionId: 20,
    typingRevision: 0,
    text: '第二段',
    elapsedSeconds: r1.elapsedSeconds,
    durationLimit: 300,
    restoreCount: r1.restoreCount,
    totalGraceSeconds: r1.totalGraceSeconds,
    savedAt: now,
  }, storage)
  draft = loadTypingLocalDraft({ ownerUserId: '1040', lessonId: 10, questionId: 20, typingRevision: 0, now }, storage)

  // 第 2 次掉线 30 秒：宽限 30 秒 => 累计宽限 75s，耗时不倒退
  now += 30_000
  const r2 = resolveTypingDraftRestore({ draft, hasSubmitted: false, durationLimit: 300, now })
  assert.equal(r2.elapsedSeconds, 115)
  assert.equal(r2.restoreCount, 2)
  assert.equal(r2.totalGraceSeconds, 75)

  saveTypingLocalDraft({
    ownerUserId: '1040',
    lessonId: 10,
    questionId: 20,
    typingRevision: 0,
    text: '第三段',
    elapsedSeconds: r2.elapsedSeconds,
    durationLimit: 300,
    restoreCount: r2.restoreCount,
    totalGraceSeconds: r2.totalGraceSeconds,
    savedAt: now,
  }, storage)
  draft = loadTypingLocalDraft({ ownerUserId: '1040', lessonId: 10, questionId: 20, typingRevision: 0, now }, storage)

  // 第 3 次刷新（已达次数上限 2）：0 宽限，离线 40 秒全部计入耗时 => 155s
  now += 40_000
  const r3 = resolveTypingDraftRestore({ draft, hasSubmitted: false, durationLimit: 300, now })
  assert.equal(r3.elapsedSeconds, 155)
  assert.equal(r3.restoreCount, 2)
  assert.equal(r3.totalGraceSeconds, 75)
})

test('parseServerSubmitTimeMs 兼容多种服务端时间格式', () => {
  assert.equal(parseServerSubmitTimeMs(null), 0)
  assert.equal(parseServerSubmitTimeMs({ submitTime: 1700000000000 }), 1700000000000)
  assert.ok(parseServerSubmitTimeMs({ submitTime: '2026-12-17 15:26:50' }) > 0)
})
